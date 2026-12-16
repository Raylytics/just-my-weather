import AppTrackingTransparency
import Appodeal
import InMobiCMP
import OSLog
import Shared
import UIKit

/// iOS twin of Android's AdsConsent + ConsentGateway + AdBanner: the consent
/// platform decides whether ads may run, Apple's tracking prompt (ATT)
/// follows where it allows, and the ad SDK starts only after.
///
/// google-ads-exit Stage B: the InMobi CMP is the consent platform and
/// Appodeal mediation (on Appodeal's own network accounts) serves the
/// banner. The order on a launch that reaches here (IosApp only calls
/// `gather` once the store has said the user does not own Remove Ads):
///
///   1. the CMP loads, and shows its form where the law asks (EEA, UK,
///      Switzerland; the US opt-out notice under state law) — `gather` waits
///      for it to settle: form dismissed, no form needed, an error, or a
///      timeout for a launch with no network;
///   2. Apple's ATT prompt, only for someone who said yes on that form
///      (AdsRules.mayAskToTrack: AGREE under the TCF, a US notice closed
///      with no opt-out) or who is where no form applies. Never after a
///      refusal, an opt-out or a form closed unanswered: App Review rejects
///      a tracking prompt that follows a "no" (5.1.1(iv), 0.5.0 (7)).
///      `shouldDisplayIDFA: false` keeps the CMP from showing the prompt
///      itself, so it is never stacked on the form;
///   3. only once ATT HAS an answer does Appodeal initialize, banner type
///      only, and every banner loads from its init callback, never before.
///
/// Step 3 is an invariant, not an ordering nicety: `Appodeal.initialize`
/// runs Appodeal's own bundled consent manager (Stack Consent Manager), whose
/// flow ends in an "ATT step" that asks Apple's question by itself whenever
/// it is still open, and Appodeal documents no way to turn that off (seen
/// in the debugger 2026-12-16: an opt-out on the US notice, no prompt from
/// this class, and Appodeal's prompt four seconds after it initialized).
/// So where the question may not be asked, the SDK does not start and
/// there is no banner: someone who said no gets no ads and no prompt, until
/// they change the choice in Settings > Ads > Privacy choices.
///
/// Consent reaches the networks through storage: the CMP writes the IAB TCF
/// and GPP strings to UserDefaults and Appodeal's SDK and its networks read
/// them there. Nothing here calls Appodeal's own consent manager (it needs
/// an AdMob account this project does not use) and nothing sets
/// `setNonPersonalized`, so the CMP governs.
///
/// Blank ids (a clone without Config/Ads.xcconfig) mean no CMP, no ATT, no
/// SDK and no banner: the app runs ad-free, and the release scripts refuse
/// to cut it that way (scripts/ios/common.sh, require_ads_configured).
final class AdsService: NSObject, AdsBridge {
    private let appKey: String
    private let pcode: String

    private enum Phase { case idle, inFlight, settled }
    private var phase: Phase = .idle
    /// Every `gather` caller, kept for the app's life: each is told when the
    /// request settles and again whenever a later choice changes the answer
    /// (IosApp re-reads `canRequestAds` and `privacyOptionsRequired` in it).
    private var listeners: [() -> Void] = []
    private var timeout: DispatchWorkItem?
    /// After the CMP loads, a short grace in which a form may still appear;
    /// if none does, there is nothing to wait for and the request settles.
    private var grace: DispatchWorkItem?
    /// A CMP form is on screen.
    private var formVisible = false
    /// A choice was made on the form; polling for the form to leave the
    /// screen, since the US notice sends no dismissed status of its own.
    private var closeWatch: DispatchWorkItem?
    /// When a choice landed on the form now up; the close watch's 60 s cap
    /// counts from here, and only once there is a choice.
    private var choiceAt: Date?
    /// The CMP's screens have been on screen since the form went visible;
    /// until then an empty screen means "not presented yet", not "closed".
    private var seenOnScreen = false
    /// The form's screens leaving counts as its closing (see watchForClose).
    private var closeWhenGone = false

    /// The CMP has answered on this launch: loaded with no form to come, a
    /// form closed, or an error. Until then the stored IAB keys are an
    /// earlier launch's answer and may be stale (consent expired, a new
    /// vendor list, the user moved), so they may size the banner's slot
    /// (`bannerHeight`) but never start ATT or Appodeal — including when the
    /// request settled on the offline timeout (roborev 6989/6991, the Android
    /// twin's `answeredThisLaunch` in AdsRules.kt).
    private var answered = false
    /// The CMP loaded on this launch, so its ping says which regime applies
    /// here and now. Apple's tracking prompt waits for that: on a launch
    /// where the CMP errored or never answered, a US state with an opt-out
    /// notice cannot be told from a place with no form at all.
    private var cmpLoaded = false
    /// Which regulation's form is up, and what has been answered on this
    /// showing of it: for recording the US notice's answer (recordUsChoice).
    private var visibleRegulation: Regulations = .na
    private var answeredOnThisForm = false
    private var optedOutOnThisForm = false
    /// Apple's prompt was requested and came back with the question still
    /// open (iOS could not show it). Until the next activation retries, no
    /// banner slot is held for an ask that is not coming.
    private var askCameBackOpen = false

    /// `startAdsIfAllowed` is in the tracking prompt; a second trigger waits.
    private var adsStarting = false
    private var afterStart: [() -> Void] = []
    private var sdkStarted = false
    private var sdkInitialized = false
    /// The consent and ad sequence, for Stage C and for the field: every CMP
    /// event with its status, and the SDK's start. Unified log, "ads".
    private let log = Logger(subsystem: Bundle.main.bundleIdentifier ?? "JustMyWeather", category: "ads")
    /// Banners handed to Compose before the SDK finished initializing; they
    /// load from the init callback.
    private let banners = NSHashTable<APDBannerView>.weakObjects()
    /// The follow-up for a privacy-options form the user opened from Settings.
    private var privacyOptionsDone: (() -> Void)?

    override init() {
        let info = Bundle.main.infoDictionary ?? [:]
        appKey = AdsRules.id(info["JMWAppodealAppKey"])
        pcode = AdsRules.id(info["JMWInMobiPcode"])
        super.init()
    }

    private var configured: Bool { AdsRules.configured(appKey: appKey, pcode: pcode) }

    // MARK: AdsBridge

    /// Called from the shared code's background scope; everything here is
    /// UIKit and the CMP's web view, and the request state is read by the
    /// CMP's callbacks on the main queue, so the whole thing hops there.
    func gather(host: UIViewController, done: @escaping () -> Void) {
        DispatchQueue.main.async { self.gatherOnMain(host: host, done: done) }
    }

    private func gatherOnMain(host: UIViewController, done: @escaping () -> Void) {
        log.info("gather: phase=\(String(describing: self.phase)) configured=\(self.configured)")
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
            // No network on a first launch: the CMP cannot answer, and the
            // `gather` callers must not wait forever. Before an answer there are no ads, so settling early
            // is safe; the CMP keeps loading, and its answer, when it comes,
            // starts ads on this launch (the late-load branch of cmpDidLoad,
            // or formClosed).
            let item = DispatchWorkItem { [weak self] in self?.settle() }
            timeout = item
            DispatchQueue.main.asyncAfter(deadline: .now() + 15, execute: item)
            ChoiceCmp.shared.startChoice(
                pcode: pcode,
                delegate: self,
                ccpaDelegate: self,
                gbcDelegate: nil,
                shouldDisplayIDFA: false,
                style: nil
            )
        }
    }

    /// Whether a banner may show: the consent platform allows ads, and
    /// Apple's tracking question is answered or about to be asked
    /// (AdsRules.adsMayRun). The shared code sizes the banner's slot and
    /// words Settings > Ads from this, so it is false for someone the app
    /// will not ask and so will not start the SDK for. (It reads stored
    /// answers, so on a launch where the CMP has not answered yet it can
    /// hold the slot before the SDK is up; see `answered`.)
    func canRequestAds() -> Bool {
        AdsRules.adsMayRun(
            consentAllowsAds: consentAllowsAds(),
            trackingAnswered: trackingAnswered,
            mayAskToTrack: !askCameBackOpen && mayAskToTrack()
        )
    }

    /// What the CMP last said, persisted by it across launches in the IAB
    /// keys (so a stored choice holds offline, or while the CMP is failing
    /// to load this time). The decision is AdsRules.canRequestAds; this
    /// reads the stored keys and, when nothing is stored yet, the SDK's
    /// live answer. The ping is asked only when the stored key is absent:
    /// before the CMP has loaded it is nil, and the rule then says no ads.
    private func consentAllowsAds() -> Bool {
        guard configured else { return false }
        let defaults = UserDefaults.standard
        let stored = defaults.object(forKey: "IABTCF_gdprApplies") as? Int
        return AdsRules.canRequestAds(
            configured: true,
            storedGdprApplies: stored,
            pingGdprApplies: stored == nil ? ChoiceCmp.shared.ping().gdprApplies : nil,
            tcString: defaults.string(forKey: "IABTCF_TCString"),
            purposeConsents: defaults.string(forKey: "IABTCF_PurposeConsents")
        )
    }

    /// Apple's tracking question has an answer (allowed, denied, or
    /// restricted by the device), so nothing can ask it again.
    private var trackingAnswered: Bool { ATTrackingManager.trackingAuthorizationStatus != .notDetermined }

    /// Whether the consent platform's answer leaves Apple's question open to
    /// ask (AdsRules.mayAskToTrack; this reads what the CMP and the US
    /// notice's callback stored).
    private func mayAskToTrack() -> Bool {
        guard configured else { return false }
        let defaults = UserDefaults.standard
        let ping = ChoiceCmp.shared.ping()
        // GDPR applies if either the stored key or the live CMP says so: a
        // stale 0 written in another country must not open the question.
        let stored = (defaults.object(forKey: "IABTCF_gdprApplies") as? Int).map { $0 == 1 }
        let gdprApplies = (stored == true || ping.gdprApplies == true) ? true : (stored ?? ping.gdprApplies)
        return AdsRules.mayAskToTrack(
            consentAllowsAds: consentAllowsAds(),
            cmpLoaded: cmpLoaded,
            gdprApplies: gdprApplies,
            purposeConsents: defaults.string(forKey: "IABTCF_PurposeConsents"),
            vendorConsents: defaults.string(forKey: "IABTCF_VendorConsents"),
            usRegulationApplies: ping.usRegulationApplies,
            usChoice: defaults.string(forKey: AdsRules.usTrackingChoiceKey).flatMap(AdsRules.UsTrackingChoice.init)
        )
    }

    /// A "Privacy choices" entry is owed wherever a form applies (AdsRules).
    func privacyOptionsRequired() -> Bool {
        guard configured else { return false }
        let ping = ChoiceCmp.shared.ping()
        return AdsRules.privacyOptionsRequired(
            configured: true, gdprApplies: ping.gdprApplies, usRegulationApplies: ping.usRegulationApplies
        )
    }

    func showPrivacyOptions(host: UIViewController, done: @escaping () -> Void) {
        guard configured else { return done() }
        let ping = ChoiceCmp.shared.ping()
        privacyOptionsDone = done
        if ping.gdprApplies == true {
            ChoiceCmp.shared.forceDisplayUI()
        } else if ping.usRegulationApplies {
            ChoiceCmp.shared.showUSRegulations(ccpaDelegate: self)
        } else {
            privacyOptionsDone = nil
            done()
        }
    }

    /// Appodeal's banner is 320x50 stretched to the width (smart sizing),
    /// so its height is 50 points wherever a banner may show at all.
    func bannerHeight(widthPoints: Double) -> Double { canRequestAds() ? 50 : 0 }

    func makeBanner(widthPoints: Double, host: UIViewController) -> UIView {
        let view = APDBannerView(size: kAPDAdSize320x50, rootViewController: host)
        view.usesSmartSizing = true
        view.frame = CGRect(x: 0, y: 0, width: widthPoints, height: 50)
        view.autoresizingMask = [.flexibleWidth]
        banners.add(view)
        if sdkInitialized { view.loadAd() }
        return view
    }

    // MARK: The consent request settling

    /// Once per request: the CMP has answered (or cannot). Where its answer
    /// allows, the tracking prompt follows (startAdsIfAllowed), then the SDK
    /// starts; the callers waiting on `gather` run after that, so they read
    /// the answer the ATT prompt left (the location prompt was asked before
    /// all of it, ComposeView).
    private func settle() {
        guard phase == .inFlight else { return }
        log.info("consent settled: consentAllowsAds=\(self.consentAllowsAds())")
        phase = .settled
        timeout?.cancel()
        timeout = nil
        grace?.cancel()
        grace = nil
        startAdsIfAllowed { [weak self] in self?.notifyListeners() }
    }

    private func notifyListeners() {
        listeners.forEach { $0() }
    }

    /// Whenever the answer may have changed (the request settling, a
    /// privacy-options form closing, a form that came in after the offline
    /// timeout), where the consent platform allows ads:
    ///
    /// - Apple's question already answered: Appodeal starts, if it is not up.
    /// - still open and it may be asked (mayAskToTrack): it is asked, then
    ///   Appodeal starts. So someone who opted out at launch and later
    ///   accepts in Privacy choices is asked when that form closes.
    /// - still open and it may NOT be asked: nothing starts (see the type's
    ///   comment: Appodeal would ask it itself).
    ///
    /// [then] runs after whichever applies. While the prompt is up, a second
    /// trigger queues its follow-up behind the first rather than asking again.
    private func startAdsIfAllowed(then: @escaping () -> Void) {
        if adsStarting {
            afterStart.append(then)
            return
        }
        guard answered, consentAllowsAds(), !sdkStarted else { return then() }
        let ask = !trackingAnswered && mayAskToTrack()
        log.info("ads: trackingAnswered=\(self.trackingAnswered) mayAskToTrack=\(ask) cmpLoaded=\(self.cmpLoaded) usChoice=\(UserDefaults.standard.string(forKey: AdsRules.usTrackingChoiceKey) ?? "none", privacy: .public)")
        guard trackingAnswered || ask else {
            log.info("ads: held. The tracking question is open and may not be asked after this consent answer")
            return then()
        }
        adsStarting = true
        afterStart.append(then)
        askToTrack { [weak self] in
            guard let self else { return }
            self.startAppodeal()
            self.adsStarting = false
            let queued = self.afterStart
            self.afterStart.removeAll()
            queued.forEach { $0() }
        }
    }

    /// Apple's prompt, where it is still open and the consent platform's
    /// answer allows asking — never on top of that form, never after a no
    /// on it, and never where ads won't run.
    ///
    /// iOS shows it only to an active app: asked from an inactive one (a
    /// system alert still up, the app switcher, a launch that went to the
    /// background), it answers at once without asking, and nothing would ask
    /// again until the next cold launch. So an inactive app waits for the
    /// next activation and asks then, if it still may (the choice can have
    /// changed meanwhile); Appodeal waits with it.
    private func askToTrack(then: @escaping () -> Void) {
        guard !trackingAnswered, mayAskToTrack() else { return then() }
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
    /// SDK stays down (startAppodeal's guard), the banner's slot is given
    /// up, and the next time the app becomes active the whole decision runs
    /// again, once per failed ask.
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

    /// Only with Apple's question answered: with it open, Appodeal's own
    /// consent manager would ask it (the type's comment). The callers have
    /// checked; this is the last line of that invariant.
    private func startAppodeal() {
        guard !sdkStarted else { return }
        guard trackingAnswered else {
            log.info("appodeal: not starting, the tracking question is still open")
            return
        }
        sdkStarted = true
        log.info("appodeal: initializing (banner)")
        #if DEBUG
            // Test creatives, 100% fill, so a debug build never serves a real
            // ad; verbose logs name the networks that answered (Stage C).
            Appodeal.setTestingEnabled(true)
            Appodeal.setLogLevel(.verbose)
        #endif
        Appodeal.setSmartBannersEnabled(true)
        Appodeal.setInitializationDelegate(self)
        Appodeal.initialize(withApiKey: appKey, types: .banner)
    }
}

// MARK: - Appodeal

extension AdsService: AppodealInitializationDelegate {
    /// The one place a banner is asked to load.
    func appodealSDKDidInitialize() {
        log.info("appodeal: initialized; loading \(self.banners.count) banner(s)")
        sdkInitialized = true
        banners.allObjects.forEach { $0.loadAd() }
    }
}

// MARK: - InMobi CMP

extension AdsService: ChoiceCmpDelegate, CCPADelegate {
    /// Loaded. Whether a form is coming is read from what the CMP has
    /// stored: under the TCF, no TC string yet means the form; under US
    /// state law, a notice not yet shown means the notice; elsewhere, or
    /// with a choice on file, nothing. With nothing coming the request
    /// settles after a short grace (a re-consent form would show by then);
    /// with a form coming it waits for the form, with a longer backstop than
    /// the offline timeout since the page is loading over the network.
    func cmpDidLoad(info: PingResponse) {
        log.info("cmp loaded: gdprApplies=\(String(describing: info.gdprApplies)) usRegulation=\(info.usRegulationApplies) display=\(info.displayStatus.rawValue) status=\(info.cmpStatus.rawValue)")
        cmpLoaded = true
        let expected = formExpected(info)
        if phase == .settled {
            // Loaded after the request settled on the offline timeout. With no
            // form expected, the same grace as below (a re-consent form, which
            // formExpected cannot see, would show by then): if none shows,
            // this is the launch's answer and ads may start now. A form that
            // does show records the answer when it closes (formClosed).
            // Either way the ping now says which form applies: the callers
            // re-read it (the Privacy choices row).
            guard !formVisible, !expected else { return notifyListeners() }
            let item = DispatchWorkItem { [weak self] in
                guard let self, !self.formVisible else { return }
                self.answered = true
                self.startAdsIfAllowed { [weak self] in self?.notifyListeners() }
            }
            grace = item
            DispatchQueue.main.asyncAfter(deadline: .now() + 2, execute: item)
            return
        }
        // With a form to come the CMP has not answered yet; formClosed does.
        if !expected { answered = true }
        guard phase == .inFlight, !formVisible else { return }
        if expected {
            timeout?.cancel()
            let item = DispatchWorkItem { [weak self] in self?.settle() }
            timeout = item
            DispatchQueue.main.asyncAfter(deadline: .now() + 60, execute: item)
            return
        }
        let item = DispatchWorkItem { [weak self] in
            guard let self, !self.formVisible else { return }
            self.settle()
        }
        grace = item
        DispatchQueue.main.asyncAfter(deadline: .now() + 2, execute: item)
    }

    /// The decision is AdsRules.formExpected; this reads what the CMP stored.
    private func formExpected(_ info: PingResponse) -> Bool {
        let defaults = UserDefaults.standard
        return AdsRules.formExpected(
            gdprApplies: info.gdprApplies,
            usRegulationApplies: info.usRegulationApplies,
            tcString: defaults.string(forKey: "IABTCF_TCString"),
            usNoticeShown: defaults.bool(forKey: "INMOBI_MSPA_Shown")
        )
    }

    func didReceiveIABVendorConsent(gdprData: GDPRData, updated: Bool) {
        log.info("cmp iab consent: gdprApplies=\(String(describing: gdprData.gdprApplies)) updated=\(updated) tc=\(gdprData.tcString.isEmpty ? "empty" : "set")")
        if updated { choiceMade() }
    }

    func didReceiveNonIABVendorConsent(nonIabData: NonIABData, updated: Bool) {}

    /// Google's Additional Consent string carries AppLovin (provider 1301),
    /// which Appodeal mediates; the AppLovin SDK reads it from storage, so
    /// nothing is forwarded here.
    func didReceiveAdditionalConsent(acData: ACData, updated: Bool) {
        log.info("cmp additional consent: updated=\(updated) ac=\(acData.acString.isEmpty ? "empty" : "set")")
    }

    /// The US notice's answer, recorded for the tracking prompt's rule
    /// (AdsRules.mayAskToTrack) on this launch and every later one.
    func didReceiveUSRegulationsConsent(usRegData: USRegulationsData) {
        log.info("cmp us regulations consent: gpp=\(usRegData.gppString.isEmpty ? "empty" : "set") sale=\(usRegData.SaleOptOut) sharing=\(usRegData.SharingOptOut) targeted=\(usRegData.TargetedAdvertisingOptOut) personalData=\(usRegData.PersonalDataConsents) additional=\(usRegData.AdditionalDataProcessingConsents) sensitive=\(usRegData.SensitiveDataProcessing, privacy: .public) formVisible=\(self.formVisible)")
        if let choice = AdsRules.usTrackingChoice(
            saleOptOut: usRegData.SaleOptOut,
            sharingOptOut: usRegData.SharingOptOut,
            targetedAdvertisingOptOut: usRegData.TargetedAdvertisingOptOut,
            personalDataConsents: usRegData.PersonalDataConsents
        ) { recordUsChoice(choice) }
        choiceMade()
    }

    /// The older CCPA notice's answer, for a portal configured that way.
    func didReceiveCCPAConsent(string: String) {
        log.info("cmp ccpa consent: \(string, privacy: .public) formVisible=\(self.formVisible)")
        if let choice = AdsRules.usTrackingChoice(usPrivacyString: string) { recordUsChoice(choice) }
        choiceMade()
    }

    /// Keeps what AdsRules.usChoiceToKeep says to keep: an opt-out always,
    /// a yes only as a choice made on the notice now up, an unanswered
    /// notice only where nothing was on file.
    private func recordUsChoice(_ reported: AdsRules.UsTrackingChoice) {
        let defaults = UserDefaults.standard
        let onFile = defaults.string(forKey: AdsRules.usTrackingChoiceKey).flatMap(AdsRules.UsTrackingChoice.init)
        let keep = AdsRules.usChoiceToKeep(
            onFile: onFile, reported: reported, noticeUp: formVisible, optedOutOnThisNotice: optedOutOnThisForm
        )
        if formVisible, reported != .unanswered {
            answeredOnThisForm = true
            if reported == .optedOut { optedOutOnThisForm = true }
        }
        log.info("us notice: reported=\(reported.rawValue, privacy: .public) kept=\(keep?.rawValue ?? "none", privacy: .public)")
        defaults.set(keep?.rawValue, forKey: AdsRules.usTrackingChoiceKey)
    }

    /// A form is leaving the screen. A US notice that leaves with no answer
    /// given on it is recorded as that (not a yes), unless an earlier answer
    /// is on file. Call before resetFormWatch.
    private func noteFormLeaving() {
        guard formVisible, visibleRegulation == .mspa || visibleRegulation == .ccpa, !answeredOnThisForm else { return }
        recordUsChoice(.unanswered)
    }

    /// A choice landed while a form was up. The TCF form reports its own
    /// dismissal; the US notice does not (its confirmation alert closes
    /// quietly), so the CMP's screens are polled (cmpOnScreen) until they
    /// have left, and then the tracking prompt can follow without stacking;
    /// the SDK's ping is not used, as it reads not-visible too early.
    /// A minute after the CHOICE the request settles regardless: the choice
    /// is made, so nothing can stack on a form still being answered, and
    /// screens that never clear must not hold the launch sequence forever.
    /// A watch started by a non-visible UI status with no choice yet has no
    /// cap: the user may read the form as long as they like (open-frame
    /// roborev 7024).
    private func choiceMade() {
        guard formVisible else { return }
        if choiceAt == nil { choiceAt = Date() }
        // A choice means the form was up, even if its screens are already
        // gone by the time the callback lands.
        seenOnScreen = true
        closeWhenGone = true
        if closeWatch == nil { watchForClose() }
    }

    /// Runs every half second for as long as a form is up (from its visible
    /// status). It keeps the CMP's buttons working (releaseFocusUnderForm),
    /// and it notices the form leaving after a choice, or after a non-visible
    /// status that came while its screens were still up. A form up with no
    /// choice yet is never closed on its screens alone: the TCF form moves
    /// between its layers by dismissing one screen and presenting the next,
    /// and a form swiped away reports it (the US notice sends "User
    /// dismissed US regulation screen", seen 2026-11-28). The screens must
    /// have been seen first, so a form not yet presented is not taken for
    /// one already gone.
    private func watchForClose() {
        closeWatch = nil
        guard formVisible else { return }
        let stillUp = Self.cmpOnScreen()
        if stillUp {
            seenOnScreen = true
            Self.releaseFocusUnderForm()
        }
        let capped = choiceAt.map { Date().timeIntervalSince($0) >= 60 } ?? false
        let gone = !stillUp && seenOnScreen
        if !(gone && closeWhenGone), !capped {
            let item = DispatchWorkItem { [weak self] in self?.watchForClose() }
            closeWatch = item
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.5, execute: item)
            return
        }
        let how = stillUp ? " (its screens still up a minute after the choice; settling anyway)"
            : choiceAt == nil ? " (left without a choice)" : ""
        log.info("cmp form closed\(how, privacy: .public)")
        noteFormLeaving()
        resetFormWatch()
        formClosed()
    }

    private func resetFormWatch() {
        closeWatch?.cancel()
        closeWatch = nil
        choiceAt = nil
        seenOnScreen = false
        closeWhenGone = false
        formVisible = false
    }

    /// The TCF form's first-layer AGREE sends its action to no target (the
    /// SDK loads that screen's nib without an owner), so UIKit delivers it
    /// along the responder chain from the window's first responder. Compose
    /// keeps its own input view first responder, under the form, and that
    /// chain never reaches the CMP's controller: the tap was dropped
    /// (just-my-weather-2c8; DISAGREE and More options have real targets,
    /// which is why they worked). With no first responder UIKit starts from
    /// the button itself and reaches the controller. A first responder of
    /// the CMP's own (a search field in its vendor list) is left alone.
    static func releaseFocusUnderForm() {
        FirstResponder.current = nil
        UIApplication.shared.sendAction(#selector(UIResponder.jmwReportFirstResponder), to: nil, from: nil, for: nil)
        guard let responder = FirstResponder.current else { return }
        FirstResponder.current = nil
        var owner: UIResponder? = responder
        while let current = owner {
            if String(reflecting: type(of: current)).hasPrefix("InMobiCMP.") { return }
            owner = current.next
        }
        responder.resignFirstResponder()
    }

    func didReceiveActionButtonTap(action: ActionButtons) {}

    /// The request is settled the moment the CMP is not showing anything:
    /// a form dismissed, a form not needed here, a stored choice applied.
    /// While a form is up the timeout is withdrawn — the user takes as long
    /// as they take. A form closing after the request already settled (the
    /// privacy-options form, or a first-launch form that outlived the
    /// offline timeout) may have changed the answer, so ads start then too.
    func cmpUIStatusChanged(info: DisplayInfo) {
        log.info("cmp ui: display=\(info.displayStatus.rawValue) regulation=\(info.regulationShown.rawValue) message=\(info.displayMessage, privacy: .public)")
        switch info.displayStatus {
        case .visible:
            if !formVisible {
                seenOnScreen = false
                closeWhenGone = false
                answeredOnThisForm = false
                optedOutOnThisForm = false
            }
            visibleRegulation = info.regulationShown
            formVisible = true
            timeout?.cancel()
            timeout = nil
            grace?.cancel()
            grace = nil
            if closeWatch == nil { watchForClose() }
        default: // hidden, disabled, dismissed
            // Trust it only once the CMP's screens are really gone: its status
            // and its UI disagree (see cmpOnScreen); otherwise watch until
            // they leave.
            if formVisible, Self.cmpOnScreen() {
                seenOnScreen = true
                closeWhenGone = true
                if closeWatch == nil { watchForClose() }
                return
            }
            noteFormLeaving()
            resetFormWatch()
            formClosed()
        }
    }

    /// Whether any of the CMP's screens is on screen: a view controller from
    /// the InMobiCMP module (MSPAViewController for the US notice,
    /// MainPrivacyController for the TCF form, ...) anywhere in a visible
    /// window's presentation chain or its children. Seen in open-frame on the
    /// iOS 27 simulator 2026-11-05 (same SDK, same logic as here): after
    /// Accept all, `ping().displayStatus` read not-visible while the US
    /// notice and then its "choices saved" alert were still up, so Apple's
    /// tracking prompt was stacked on the notice and Appodeal started before
    /// the user had closed it.
    static func cmpOnScreen() -> Bool {
        func isCmp(_ vc: UIViewController) -> Bool {
            if String(reflecting: type(of: vc)).hasPrefix("InMobiCMP.") { return true }
            return vc.children.contains(where: isCmp)
        }
        for scene in UIApplication.shared.connectedScenes {
            guard let windowScene = scene as? UIWindowScene else { continue }
            for window in windowScene.windows where !window.isHidden {
                var vc = window.rootViewController
                while let current = vc {
                    if isCmp(current) { return true }
                    vc = current.presentedViewController
                }
            }
        }
        return false
    }

    /// An error is an answer too: no form will come. Ads stay off unless a
    /// stored choice allows them (`canRequestAds` reads the IAB keys the CMP
    /// persisted on an earlier launch).
    func cmpDidError(error: Error) {
        log.error("cmp error: \(error.localizedDescription, privacy: .public)")
        // Whatever it said before, the CMP is not a witness for this launch
        // any more: no tracking prompt on its word (AdsRules.mayAskToTrack).
        cmpLoaded = false
        resetFormWatch()
        formClosed()
    }

    /// A form closing after the request settled may have changed the
    /// answer: ads start where they now may, then every `gather` caller is
    /// told (the shared state re-reads), then the privacy-options follow-up.
    private func formClosed() {
        answered = true
        if phase == .inFlight {
            settle()
            return
        }
        let done = privacyOptionsDone
        privacyOptionsDone = nil
        startAdsIfAllowed { [weak self] in
            self?.notifyListeners()
            done?()
        }
    }

    /// The user travelled into another regulation's territory; the CMP has
    /// re-evaluated and will show its form on the next request. Nothing to
    /// do now: what applies is re-read whenever `canRequestAds` is asked.
    func userDidMoveToOtherState() {}
}

/// Where `releaseFocusUnderForm` learns the current first responder: UIKit
/// has no public getter, but an action sent to no target is delivered to it.
private enum FirstResponder {
    static weak var current: UIResponder?
}

extension UIResponder {
    @objc fileprivate func jmwReportFirstResponder() {
        FirstResponder.current = self
    }
}
