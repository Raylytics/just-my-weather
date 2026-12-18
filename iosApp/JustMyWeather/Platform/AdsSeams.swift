import AppTrackingTransparency
import GoogleMobileAds
import OSLog
import UIKit
import UserMessagingPlatform

// What AdsService needs from the outside world, one small protocol each, and
// the real thing behind each. AdsService holds the ORDER of events (consent,
// then Apple's tracking prompt where allowed, then the ad SDK); these hold
// the SDK calls. AdsServiceTests puts fakes behind the protocols and walks
// the order without Google, Apple or a clock, because three of the four App
// Review rejections were about that order (docs/APP_REVIEW.md).
//
// One contract for all of them: every completion handler is called on the
// main queue, and never before the call that took it has returned. The
// implementations below hop there themselves; the SDKs promise no queue.

/// The unified log's "ads" category: the consent and ad sequence, for the
/// consent path check (scripts/ios/check-consent-paths.sh judges on these
/// lines) and for the field.
enum AdsLog {
    static let ads = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JustMyWeather", category: "ads")
}

/// The IAB keys a consent platform writes to UserDefaults for ad SDKs to
/// read: the TCF ones where the EEA consent form applies, the GPP ones for
/// a US opt-out. Absent keys are nil.
struct StoredConsent: Equatable {
    /// `IABTCF_gdprApplies`: 1 where the consent form applies.
    var gdprApplies: Int?
    /// `IABTCF_PurposeConsents`: one character per purpose, "1" for a yes.
    var purposeConsents: String?
    /// `IABTCF_VendorConsents`: one character per vendor.
    var vendorConsents: String?
    /// `IABGPP_HDR_GppString`.
    var gppString: String?
    /// `IABGPP_GppSID`: the section ids, joined by `_`.
    var gppSectionIds: String?
}

/// Google's consent platform (UMP), as far as AdsService uses it.
protocol ConsentPlatform: AnyObject {
    /// Google's own gate, which UMP keeps across launches. Also true for
    /// someone who refused: they get ads without the advertising id.
    var canRequestAds: Bool { get }
    /// UMP's consent status: 0 unknown, 1 required, 2 not required,
    /// 3 obtained (AdsRules.consentState reads it).
    var status: Int { get }
    /// UMP's privacy options status, for the log only: 0 unknown,
    /// 1 required, 2 not required.
    var privacyOptionsStatus: Int { get }
    /// Whether a "Privacy choices" entry is owed here.
    var privacyOptionsRequired: Bool { get }
    var stored: StoredConsent { get }

    /// Asks Google which messages apply here, on this launch.
    func requestUpdate(done: @escaping (Error?) -> Void)
    /// Loads and shows the consent form if one is due; [done] once it has
    /// closed, or at once where none is due.
    func presentFormIfRequired(from host: UIViewController, done: @escaping (Error?) -> Void)
    /// The form reached from Privacy choices.
    func presentPrivacyOptions(from host: UIViewController, done: @escaping (Error?) -> Void)
}

/// Apple's tracking question (ATT).
protocol TrackingPrompt: AnyObject {
    /// The question has an answer (allowed, denied, or restricted by the
    /// device), so nothing can ask it again.
    var answered: Bool { get }
    /// Asks. [done] gets the authorization status's raw value, which is
    /// "not determined" (0) when iOS could not show the prompt.
    func request(done: @escaping (UInt) -> Void)
}

/// The ad SDK: starting it, and its banner.
protocol AdNetwork: AnyObject {
    func start()
    /// The anchored adaptive banner's height for this width.
    func bannerHeight(widthPoints: Double) -> Double
    /// A banner view, not yet loading.
    func makeBanner(widthPoints: Double, unitID: String, host: UIViewController) -> UIView
    /// Asks a banner from `makeBanner` for an ad. Only after `start`.
    func load(_ banner: UIView)
}

/// Whether the app is in front, which is the only time iOS shows the
/// tracking prompt.
protocol AppActivity: AnyObject {
    var isActive: Bool { get }
    /// Runs [run] once, the next time the app becomes active.
    func onNextActivation(_ run: @escaping () -> Void)
}

/// Runs a work item on the main queue after a delay; the item's owner may
/// cancel it first.
typealias AdsScheduler = (_ seconds: Double, _ work: DispatchWorkItem) -> Void

// MARK: - The real ones

final class GoogleConsentPlatform: ConsentPlatform {
    private var info: ConsentInformation { ConsentInformation.shared }

    var canRequestAds: Bool { info.canRequestAds }
    var status: Int { info.consentStatus.rawValue }
    var privacyOptionsStatus: Int { info.privacyOptionsRequirementStatus.rawValue }
    var privacyOptionsRequired: Bool { info.privacyOptionsRequirementStatus == .required }

    var stored: StoredConsent {
        let defaults = UserDefaults.standard
        return StoredConsent(
            gdprApplies: defaults.object(forKey: "IABTCF_gdprApplies") as? Int,
            purposeConsents: defaults.string(forKey: "IABTCF_PurposeConsents"),
            vendorConsents: defaults.string(forKey: "IABTCF_VendorConsents"),
            gppString: defaults.string(forKey: "IABGPP_HDR_GppString"),
            gppSectionIds: defaults.object(forKey: "IABGPP_GppSID").map { "\($0)" }
        )
    }

    func requestUpdate(done: @escaping (Error?) -> Void) {
        let parameters = RequestParameters()
        #if DEBUG
            if let name = Self.debugGeography, name.hasPrefix("unreachable"),
               name == "unreachable" || !debugFailedOnce
            {
                debugFailedOnce = true
                AdsLog.ads.info("consent: debug: out of reach")
                DispatchQueue.main.async { done(DebugUnreachable()) }
                return
            }
            parameters.debugSettings = Self.debugSettings()
        #endif
        info.requestConsentInfoUpdate(with: parameters) { error in
            DispatchQueue.main.async { done(error) }
        }
    }

    func presentFormIfRequired(from host: UIViewController, done: @escaping (Error?) -> Void) {
        ConsentForm.loadAndPresentIfRequired(from: host) { error in
            DispatchQueue.main.async { done(error) }
        }
    }

    func presentPrivacyOptions(from host: UIViewController, done: @escaping (Error?) -> Void) {
        ConsentForm.presentPrivacyOptionsForm(from: host) { error in
            DispatchQueue.main.async { done(error) }
        }
    }

    #if DEBUG
        /// The `-JMWConsentGeography` launch argument, lowercased.
        private static var debugGeography: String? {
            UserDefaults.standard.string(forKey: "JMWConsentGeography")?.lowercased()
        }

        /// An `unreachable…` launch has failed a request (below).
        private var debugFailedOnce = false
        private struct DebugUnreachable: LocalizedError {
            var errorDescription: String? { "debug: the consent service was not asked" }
        }

        /// For walking each region's path on the simulator without a VPN:
        /// `xcrun simctl launch <udid> <bundle id> -JMWConsentGeography eea`
        /// (or `us`, a US state with a privacy law, or `other`). A debug
        /// build only; a simulator is a test device to UMP already.
        ///
        /// Two more walk a launch that cannot reach Google. `unreachable`
        /// fails every request of the launch here, without sending it.
        /// `unreachable-eea` (or `-us`, `-other`) fails only the first and
        /// sends every later one in that geography: the path a phone takes
        /// when its network comes back and the app returns to the front.
        private static func debugSettings() -> DebugSettings? {
            guard var name = debugGeography else { return nil }
            if name.hasPrefix("unreachable-") { name.removeFirst("unreachable-".count) }
            let settings = DebugSettings()
            switch name {
            case "eea": settings.geography = .EEA
            case "us": settings.geography = .regulatedUSState
            case "other": settings.geography = .other
            default: return nil
            }
            AdsLog.ads.info("consent: debug geography \(name, privacy: .public)")
            return settings
        }
    #endif
}

final class AppleTrackingPrompt: TrackingPrompt {
    var answered: Bool { ATTrackingManager.trackingAuthorizationStatus != .notDetermined }

    func request(done: @escaping (UInt) -> Void) {
        ATTrackingManager.requestTrackingAuthorization { status in
            DispatchQueue.main.async { done(status.rawValue) }
        }
    }
}

/// Google Mobile Ads (AdMob). It never asks Apple's tracking question.
final class GoogleAdNetwork: NSObject, AdNetwork, BannerViewDelegate {
    func start() {
        MobileAds.shared.start(completionHandler: nil)
    }

    func bannerHeight(widthPoints: Double) -> Double {
        Double(Self.bannerSize(widthPoints).size.height)
    }

    func makeBanner(widthPoints: Double, unitID: String, host: UIViewController) -> UIView {
        let banner = BannerView(adSize: Self.bannerSize(widthPoints))
        banner.adUnitID = unitID
        banner.rootViewController = host
        banner.delegate = self
        return banner
    }

    func load(_ banner: UIView) {
        (banner as? BannerView)?.load(Request())
    }

    /// The standard anchored banner. Google now steers to its "large"
    /// anchored size, which may take up to a fifth of the screen; this app
    /// is a glance, so it keeps the small one for as long as the SDK has it.
    private static func bannerSize(_ widthPoints: Double) -> AdSize {
        currentOrientationAnchoredAdaptiveBanner(width: CGFloat(widthPoints))
    }

    func bannerViewDidReceiveAd(_ bannerView: BannerView) {
        AdsLog.ads.info("banner: loaded")
    }

    func bannerView(_ bannerView: BannerView, didFailToReceiveAdWithError error: Error) {
        AdsLog.ads.error("banner: failed: \(error.localizedDescription, privacy: .public)")
    }
}

final class UIKitAppActivity: AppActivity {
    var isActive: Bool { UIApplication.shared.applicationState == .active }

    func onNextActivation(_ run: @escaping () -> Void) {
        var token: NSObjectProtocol?
        token = NotificationCenter.default.addObserver(
            forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main
        ) { _ in
            if let token { NotificationCenter.default.removeObserver(token) }
            run()
        }
    }
}
