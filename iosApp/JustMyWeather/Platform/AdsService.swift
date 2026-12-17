import AppTrackingTransparency
import GoogleMobileAds
import OSLog
import Shared
import UIKit
import UserMessagingPlatform

/// iOS twin of Android's AdsConsent + ConsentGateway + AdBanner: Google's
/// consent platform decides whether ads may run, Apple's tracking prompt
/// (ATT) follows only where its answer allows, and the ad SDK starts after.
///
/// Google Mobile Ads (AdMob) serves the banner and Google's User Messaging
/// Platform (UMP) is the consent platform, as in 0.4.0. In between, 0.4.2
/// to 0.5.0 (10) ran Appodeal behind the InMobi CMP; docs/APP_REVIEW.md has
/// why that ended (Appodeal's bundled consent manager asked Apple's
/// question and showed a second consent form by itself, with no switch for
/// either). The order on a launch that reaches here (IosApp only calls
/// `gather` once the store has said the user does not own Remove Ads):
///
///   1. UMP asks Google which messages apply here and shows the consent
///      form where one is due (EEA, UK, Switzerland). `gather` waits for it
///      to settle: form closed, no form needed, an error, or a timeout for
///      a launch with no network;
///   2. Apple's ATT prompt, only for someone who said yes on that form
///      or who is where no form asks first (AdsRules.mayAskToTrack). Never
///      after a refusal, an opt-out, or a launch where Google did not
///      answer: App Review rejects a tracking prompt that follows a "no"
///      (5.1.1(iv), 0.5.0 (7)), and one that comes before the consent form
///      (0.4.2 (4));
///   3. Google Mobile Ads starts, and every banner loads after that, never
///      before.
///
/// Two things can ask Apple's question, and only one does on any launch.
/// Google Mobile Ads never asks. UMP asks by itself when an "IDFA
/// explainer" message is published in AdMob > Privacy & messaging, which
/// it was on 2026-12-17: its "Continue" screen and then the prompt where
/// no consent form applies, the prompt alone after Consent on the form,
/// neither after a refusal. The question is then answered before step 2
/// runs, and step 2 skips it. With no explainer published, step 2 asks.
/// Either way it is asked once (docs/APP_REVIEW.md, rule 3;
/// scripts/ios/check-consent-paths.sh counts every request in the system
/// log, whoever made it, and must be rerun when the AdMob messages
/// change). Someone who said no is not asked and still
/// gets a banner: Google serves it without the advertising id, on the
/// consent UMP stored (the IAB TCF and GPP keys in UserDefaults, which the
/// ad SDK reads by itself).
///
/// Without Config/AdMob.xcconfig the ids are Google's samples: labelled
/// test ads, no forms. The release scripts refuse to cut a build that way
/// (scripts/ios/common.sh, require_ads_configured).
final class AdsService: NSObject, AdsBridge {
    private let appID: String
    private let bannerUnitID: String

    private enum Phase { case idle, inFlight, settled }
    private var phase: Phase = .idle
    /// Every `gather` caller, kept for the app's life: each is told when the
    /// request settles and again whenever a later choice changes the answer
    /// (IosApp re-reads `canRequestAds` and `privacyOptionsRequired` in it).
    private var listeners: [() -> Void] = []
    private var timeout: DispatchWorkItem?

    /// Google answered on this launch: the consent request succeeded and its
    /// form, if one was due, has closed. Until then what UMP has stored is
    /// an earlier launch's answer and may be stale (consent expired, the
    /// user moved), so it may size the banner's slot (`bannerHeight`) but
    /// never start ATT or the ad SDK. That includes a launch whose request
    /// failed, or settled on the offline timeout: App Review rejected
    /// 0.4.2 (4) for a tracking prompt that came before the consent form.
    private var answered = false
    /// Apple's prompt was requested and came back with the question still
    /// open (iOS could not show it); the next activation tries again.
    private var askCameBackOpen = false

    /// `startAdsIfAllowed` is in the tracking prompt; a second trigger waits.
    private var adsStarting = false
    private var afterStart: [() -> Void] = []
    private var sdkStarted = false
    /// The consent and ad sequence, for the consent path check and for the
    /// field. Unified log, category "ads".
    private let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JustMyWeather", category: "ads")
    /// Banners handed to Compose before the SDK started; they load when it
    /// does.
    private let banners = NSHashTable<BannerView>.weakObjects()

    override init() {
        let info = Bundle.main.infoDictionary ?? [:]
        appID = AdsRules.id(info["GADApplicationIdentifier"])
        bannerUnitID = AdsRules.id(info["JMWBannerUnitID"])
        super.init()
    }

    private var configured: Bool { AdsRules.configured(appID: appID, bannerUnitID: bannerUnitID) }

    // MARK: AdsBridge

    /// Called from the shared code's background scope; everything here is
    /// UIKit and the consent form, so the whole thing hops to the main queue.
    func gather(host: UIViewController, done: @escaping () -> Void) {
        DispatchQueue.main.async { self.gatherOnMain(host: host, done: done) }
    }

    private func gatherOnMain(host: UIViewController, done: @escaping () -> Void) {
        log.info("gather: phase=\(String(describing: self.phase), privacy: .public) configured=\(self.configured)")
        listeners.append(done)
        switch phase {
        case .settled:
            done()
        case .inFlight:
            break
        case .idle:
            guard configured else {
                phase = .settled
                done()
                return
            }
            phase = .inFlight
            // No network on a first launch: Google cannot answer, and the
            // `gather` callers must not wait forever. Before an answer there
            // are no ads and no tracking prompt, so settling early is safe;
            // the request keeps going, and its answer, when it comes, runs
            // the rest of the sequence on this launch (consentInfoUpdated).
            armTimeout(seconds: 15)
            let parameters = RequestParameters()
            #if DEBUG
                parameters.debugSettings = Self.debugSettings(log: log)
            #endif
            ConsentInformation.shared.requestConsentInfoUpdate(with: parameters) { [weak self] error in
                DispatchQueue.main.async { self?.consentInfoUpdated(error: error, host: host) }
            }
        }
    }

    /// Whether a banner may show: Google's own gate, which UMP keeps across
    /// launches (so the slot is sized before this launch's request returns).
    /// True for someone who refused consent or opted out: they get ads
    /// without the advertising id, and no tracking prompt.
    func canRequestAds() -> Bool { consentAllowsAds() }

    private func consentAllowsAds() -> Bool {
        configured && ConsentInformation.shared.canRequestAds
    }

    /// Apple's tracking question has an answer (allowed, denied, or
    /// restricted by the device), so nothing can ask it again.
    private var trackingAnswered: Bool { ATTrackingManager.trackingAuthorizationStatus != .notDetermined }

    /// Whether Google's answer leaves Apple's question open to ask
    /// (AdsRules.mayAskToTrack; this reads what UMP stored).
    private func mayAskToTrack() -> Bool {
        guard configured else { return false }
        let defaults = UserDefaults.standard
        return AdsRules.mayAskToTrack(
            consentAllowsAds: consentAllowsAds(),
            answeredThisLaunch: answered,
            consent: consentState(),
            purposeConsents: defaults.string(forKey: "IABTCF_PurposeConsents"),
            vendorConsents: defaults.string(forKey: "IABTCF_VendorConsents"),
            usOptedOut: AdsRules.usOptedOut(
                gppString: defaults.string(forKey: "IABGPP_HDR_GppString"),
                sectionIds: defaults.object(forKey: "IABGPP_GppSID").map { "\($0)" }
            )
        )
    }

    /// Which consent regime Google says applies and how far along it is,
    /// from UMP's status and the TCF key it writes. The status alone does
    /// not say which regime: it reads "required" and then "obtained" for
    /// the EEA consent form and for an IDFA explainer message alike.
    private func consentState() -> AdsRules.ConsentState {
        AdsRules.consentState(
            status: ConsentInformation.shared.consentStatus.rawValue,
            gdprApplies: UserDefaults.standard.object(forKey: "IABTCF_gdprApplies") as? Int
        )
    }

    /// A "Privacy choices" entry is owed wherever Google says so: the TCF
    /// regions (to change or withdraw consent) and the US states with an
    /// opt-out. Known once this launch's request has returned.
    func privacyOptionsRequired() -> Bool {
        configured && ConsentInformation.shared.privacyOptionsRequirementStatus == .required
    }

    func showPrivacyOptions(host: UIViewController, done: @escaping () -> Void) {
        guard configured else { return done() }
        log.info("privacy options: opening")
        ConsentForm.presentPrivacyOptionsForm(from: host) { [weak self] error in
            DispatchQueue.main.async {
                guard let self else { return done() }
                if let error {
                    self.log.error("privacy options: \(error.localizedDescription, privacy: .public)")
                }
                self.log.info("privacy options: closed. \(self.consentSummary(), privacy: .public)")
                // The answer may have changed: a yes given now is followed by
                // Apple's prompt if that is still open; an opt-out changes
                // nothing here (the ad SDK reads it from storage).
                self.startAdsIfAllowed { [weak self] in
                    self?.notifyListeners()
                    done()
                }
            }
        }
    }

    /// The anchored adaptive banner's height for this width (50 to 60
    /// points on a phone), or nothing where no banner may show.
    func bannerHeight(widthPoints: Double) -> Double {
        canRequestAds() ? Double(Self.bannerSize(widthPoints).size.height) : 0
    }

    func makeBanner(widthPoints: Double, host: UIViewController) -> UIView {
        let banner = BannerView(adSize: Self.bannerSize(widthPoints))
        banner.adUnitID = bannerUnitID
        banner.rootViewController = host
        banner.delegate = self
        banners.add(banner)
        if sdkStarted { banner.load(Request()) }
        return banner
    }

    /// The standard anchored banner. Google now steers to its "large"
    /// anchored size, which may take up to a fifth of the screen; this app
    /// is a glance, so it keeps the small one for as long as the SDK has it.
    private static func bannerSize(_ widthPoints: Double) -> AdSize {
        currentOrientationAnchoredAdaptiveBanner(width: CGFloat(widthPoints))
    }

    // MARK: The consent request

    private func armTimeout(seconds: Double) {
        timeout?.cancel()
        let item = DispatchWorkItem { [weak self] in
            guard let self else { return }
            self.log.info("consent: no answer after \(Int(seconds)) s; settling without one")
            self.settle()
        }
        timeout = item
        DispatchQueue.main.asyncAfter(deadline: .now() + seconds, execute: item)
    }

    /// Google has said which messages apply (or could not). With a form due
    /// it loads and shows now; `formDone` runs when it closes, or at once
    /// where none is due.
    private func consentInfoUpdated(error: Error?, host: UIViewController) {
        if let error {
            // No answer on this launch: no form, no tracking prompt, no ads
            // (`answered` stays false), whatever an earlier launch stored.
            log.error("consent: request failed: \(error.localizedDescription, privacy: .public)")
            return formDone(answeredNow: false)
        }
        log.info("consent: updated. \(self.consentSummary(), privacy: .public)")
        // The user reads a form for as long as they like, so the offline
        // timeout goes. A form that never arrives must not hold the launch
        // either: a minute on, with nothing on screen, the request settles.
        timeout?.cancel()
        timeout = nil
        if ConsentInformation.shared.consentStatus == .required {
            let item = DispatchWorkItem { [weak self, weak host] in
                guard let self, host?.presentedViewController == nil else { return }
                self.log.info("consent: the form has not shown after 60 s; settling without it")
                self.settle()
            }
            timeout = item
            DispatchQueue.main.asyncAfter(deadline: .now() + 60, execute: item)
        }
        ConsentForm.loadAndPresentIfRequired(from: host) { [weak self] formError in
            DispatchQueue.main.async {
                guard let self else { return }
                if let formError {
                    self.log.error("consent: form failed: \(formError.localizedDescription, privacy: .public)")
                }
                self.log.info("consent: form step done. \(self.consentSummary(), privacy: .public)")
                self.formDone(answeredNow: true)
            }
        }
    }

    /// The consent step is over for this launch. A request that outlived
    /// the offline timeout lands here too, after `settle` already ran; its
    /// answer still starts ads on this launch.
    private func formDone(answeredNow: Bool) {
        answered = answeredNow
        if phase == .inFlight { return settle() }
        startAdsIfAllowed { [weak self] in self?.notifyListeners() }
    }

    /// Once per request. Where the answer allows, the tracking prompt
    /// follows (startAdsIfAllowed), then the SDK starts; the callers waiting
    /// on `gather` run after that, so they read the state ATT left (the
    /// location prompt was asked before all of it, ComposeView).
    private func settle() {
        guard phase == .inFlight else { return }
        log.info("consent settled: answered=\(self.answered) consentAllowsAds=\(self.consentAllowsAds())")
        phase = .settled
        timeout?.cancel()
        timeout = nil
        startAdsIfAllowed { [weak self] in self?.notifyListeners() }
    }

    private func notifyListeners() {
        listeners.forEach { $0() }
    }

    /// What UMP holds, for the log: enough to see which rule decided.
    private func consentSummary() -> String {
        let info = ConsentInformation.shared
        let defaults = UserDefaults.standard
        let gdpr = (defaults.object(forKey: "IABTCF_gdprApplies") as? Int).map(String.init) ?? "unset"
        let purposes = defaults.string(forKey: "IABTCF_PurposeConsents") ?? "unset"
        let sid = defaults.object(forKey: "IABGPP_GppSID").map { "\($0)" } ?? "unset"
        let gpp = defaults.string(forKey: "IABGPP_HDR_GppString") ?? "unset"
        return "status=\(info.consentStatus.rawValue) privacyOptions=\(info.privacyOptionsRequirementStatus.rawValue)"
            + " canRequestAds=\(info.canRequestAds) gdprApplies=\(gdpr) purposes=\(purposes)"
            + " gppSid=\(sid) gpp=\(gpp)"
    }

    #if DEBUG
        /// For walking each region's path on the simulator without a VPN:
        /// `xcrun simctl launch <udid> <bundle id> -JMWConsentGeography eea`
        /// (or `us`, a US state with a privacy law, or `other`). A debug
        /// build only; a simulator is a test device to UMP already.
        private static func debugSettings(log: Logger) -> DebugSettings? {
            guard let name = UserDefaults.standard.string(forKey: "JMWConsentGeography") else { return nil }
            let settings = DebugSettings()
            switch name.lowercased() {
            case "eea": settings.geography = .EEA
            case "us": settings.geography = .regulatedUSState
            case "other": settings.geography = .other
            default: return nil
            }
            log.info("consent: debug geography \(name, privacy: .public)")
            return settings
        }
    #endif

    // MARK: Apple's tracking prompt, then the ad SDK

    /// Whenever the answer may have changed (the request settling, a
    /// privacy-options form closing, a request that came back after the
    /// offline timeout), where Google answered on this launch and allows
    /// ads:
    ///
    /// - Apple's question still open and askable (mayAskToTrack): it is
    ///   asked, then the SDK starts. So someone who refused at launch and
    ///   later consents in Privacy choices is asked when that form closes.
    /// - answered already, or not askable: the SDK starts without asking.
    ///
    /// [then] runs after whichever applies. While the prompt is up, a second
    /// trigger queues its follow-up behind the first rather than asking again.
    private func startAdsIfAllowed(then: @escaping () -> Void) {
        if adsStarting {
            afterStart.append(then)
            return
        }
        guard answered, consentAllowsAds() else { return then() }
        let ask = !trackingAnswered && !askCameBackOpen && mayAskToTrack()
        log.info("ads: trackingAnswered=\(self.trackingAnswered) mayAskToTrack=\(ask) sdkStarted=\(self.sdkStarted)")
        guard ask || !sdkStarted else { return then() }
        adsStarting = true
        afterStart.append(then)
        askToTrack { [weak self] in
            guard let self else { return }
            self.startSDK()
            self.adsStarting = false
            let queued = self.afterStart
            self.afterStart.removeAll()
            queued.forEach { $0() }
        }
    }

    /// Apple's prompt, where it is still open and Google's answer allows
    /// asking: never on top of the consent form, never after a no on it.
    ///
    /// iOS shows it only to an active app: asked from an inactive one (a
    /// system alert still up, the app switcher, a launch that went to the
    /// background), it answers at once without asking, and nothing would ask
    /// again until the next cold launch. So an inactive app waits for the
    /// next activation and asks then, if it still may (the choice can have
    /// changed meanwhile); the SDK waits with it.
    private func askToTrack(then: @escaping () -> Void) {
        guard !trackingAnswered, !askCameBackOpen, mayAskToTrack() else { return then() }
        guard UIApplication.shared.applicationState == .active else {
            log.info("att: app not active; asking once it is")
            var token: NSObjectProtocol?
            token = NotificationCenter.default.addObserver(
                forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main
            ) { [weak self] _ in
                if let token { NotificationCenter.default.removeObserver(token) }
                self?.askToTrack(then: then)
            }
            return
        }
        log.info("att: asking")
        ATTrackingManager.requestTrackingAuthorization { [weak self] status in
            DispatchQueue.main.async {
                guard let self else { return }
                self.log.info("att: answered, status=\(status.rawValue)")
                if !self.trackingAnswered { self.retryAskOnNextActivation() }
                then()
            }
        }
    }

    /// iOS returned from the request with the question still open: it could
    /// not show the prompt (seen when something else held the screen). The
    /// next time the app becomes active the decision runs again, once per
    /// failed ask.
    private func retryAskOnNextActivation() {
        log.info("att: came back still open; trying again on the next activation")
        askCameBackOpen = true
        var token: NSObjectProtocol?
        token = NotificationCenter.default.addObserver(
            forName: UIApplication.didBecomeActiveNotification, object: nil, queue: .main
        ) { [weak self] _ in
            if let token { NotificationCenter.default.removeObserver(token) }
            guard let self else { return }
            self.askCameBackOpen = false
            self.startAdsIfAllowed { [weak self] in self?.notifyListeners() }
        }
    }

    /// The one place the ad SDK starts and a waiting banner is asked to
    /// load. Its callers have checked that Google answered on this launch
    /// and allows ads; Apple's question was asked first where it may be.
    private func startSDK() {
        guard !sdkStarted else { return }
        sdkStarted = true
        log.info("admob: starting; loading \(self.banners.count) banner(s)")
        MobileAds.shared.start(completionHandler: nil)
        banners.allObjects.forEach { $0.load(Request()) }
    }
}

// MARK: - The banner

extension AdsService: BannerViewDelegate {
    func bannerViewDidReceiveAd(_ bannerView: BannerView) {
        log.info("banner: loaded")
    }

    func bannerView(_ bannerView: BannerView, didFailToReceiveAdWithError error: Error) {
        log.error("banner: failed: \(error.localizedDescription, privacy: .public)")
    }
}
