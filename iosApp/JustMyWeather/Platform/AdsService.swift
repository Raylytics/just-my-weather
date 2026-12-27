import OSLog
import Shared
import UIKit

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
/// explainer" message is published in AdMob > Privacy & messaging: its
/// "Continue" screen and then the prompt where no consent form applies,
/// the prompt alone after Consent on the form. The question is then
/// answered before step 2 runs, and step 2 skips it. That message was
/// published on 2026-12-17 and has been unpublished since 2026-12-18,
/// because UMP asks by a looser rule than this app's. With none
/// published, step 2 asks.
/// Either way it is asked once (docs/APP_REVIEW.md, rule 3;
/// scripts/ios/check-consent-paths.sh counts every request in the system
/// log, whoever made it, and must be rerun when the AdMob messages
/// change). Someone who said no is not asked and still
/// gets a banner: Google serves it without the advertising id, on the
/// consent UMP stored (the IAB TCF and GPP keys in UserDefaults, which the
/// ad SDK reads by itself).
///
/// Remove Ads ends all of it. IosApp does not call `gather` for an owner,
/// and tells this class the moment someone becomes one after the sequence
/// started (`adsRemoved`: a purchase, a restore, the store's late answer
/// for a reinstalled owner). From then on nothing here asks anything and
/// the SDK does not start.
///
/// Without Config/AdMob.xcconfig the ids are Google's samples: labelled
/// test ads, no forms. The release scripts refuse to cut a build that way
/// (scripts/ios/common.sh, require_ads_configured).
///
/// This class holds the order and nothing else. Google's two SDKs, Apple's
/// prompt, the app's active state and the clock sit behind the protocols in
/// AdsSeams.swift, so AdsServiceTests can walk the order with fakes; the
/// decisions are AdsRules'. Every method below `gather` runs on the main
/// queue: the seams call back there.
final class AdsService: NSObject, AdsBridge {
    private let appID: String
    private let bannerUnitID: String
    private let consent: ConsentPlatform
    private let tracking: TrackingPrompt
    private let network: AdNetwork
    private let activity: AppActivity
    private let schedule: AdsScheduler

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
    /// The host the latest `gather` was given. A request tried again after
    /// a failure shows its form over it. Weak: if it has gone by then, the
    /// retry waits for an activation that finds one (see
    /// retryRequestOnNextActivation).
    private weak var gatherHost: UIViewController?
    /// A failed request is waiting for the app's next activation to try
    /// again (retryRequestOnNextActivation).
    private var retryArmed = false

    /// The user owns Remove Ads (`adsRemoved`). Set once and never cleared
    /// in this run: every step below checks it before it asks Google, shows
    /// a form, asks Apple's question or starts the SDK.
    private var removed = false

    /// `startAdsIfAllowed` is in the tracking prompt; a second trigger waits.
    private var adsStarting = false
    private var afterStart: [() -> Void] = []
    private var sdkStarted = false
    /// The consent and ad sequence, for the consent path check and for the
    /// field. Unified log, category "ads".
    private let log = AdsLog.ads
    /// Banners handed to Compose before the SDK started; they load when it
    /// does.
    private let banners = NSHashTable<UIView>.weakObjects()

    /// The app's one: the ids from Info.plist, Google's SDKs, Apple's
    /// prompt, the real clock.
    override convenience init() {
        let info = Bundle.main.infoDictionary ?? [:]
        self.init(
            appID: AdsRules.id(info["GADApplicationIdentifier"]),
            bannerUnitID: AdsRules.id(info["JMWBannerUnitID"]),
            consent: GoogleConsentPlatform(),
            tracking: AppleTrackingPrompt(),
            network: GoogleAdNetwork(),
            activity: UIKitAppActivity(),
            schedule: { seconds, work in DispatchQueue.main.asyncAfter(deadline: .now() + seconds, execute: work) }
        )
    }

    init(
        appID: String,
        bannerUnitID: String,
        consent: ConsentPlatform,
        tracking: TrackingPrompt,
        network: AdNetwork,
        activity: AppActivity,
        schedule: @escaping AdsScheduler
    ) {
        self.appID = appID
        self.bannerUnitID = bannerUnitID
        self.consent = consent
        self.tracking = tracking
        self.network = network
        self.activity = activity
        self.schedule = schedule
        super.init()
    }

    private var configured: Bool { AdsRules.configured(appID: appID, bannerUnitID: bannerUnitID) }

    // MARK: AdsBridge

    /// Called from the shared code's background scope; everything here is
    /// UIKit and the consent form, so the whole thing hops to the main queue.
    func gather(host: UIViewController, done: @escaping () -> Void) {
        DispatchQueue.main.async { self.gatherOnMain(host: host, done: done) }
    }

    /// `gather`, on the main queue. Not private: AdsServiceTests starts here.
    func gatherOnMain(host: UIViewController, done: @escaping () -> Void) {
        log.info("gather: phase=\(String(describing: self.phase), privacy: .public) configured=\(self.configured)")
        listeners.append(done)
        gatherHost = host
        switch phase {
        case .settled:
            done()
        case .inFlight:
            break
        case .idle:
            guard configured, !removed else {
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
            consent.requestUpdate { [weak self] error in
                self?.consentInfoUpdated(error: error, host: host)
            }
        }
    }

    func adsRemoved() {
        DispatchQueue.main.async { self.adsRemovedOnMain() }
    }

    /// `adsRemoved`, on the main queue. Not private: AdsServiceTests starts here.
    ///
    /// Everything armed before the purchase would otherwise still run: a
    /// failed request tried again on the next activation (and its form, over
    /// "Ads removed"), a first answer that arrives late, Apple's question
    /// parked until the app is in front (which is right after the purchase
    /// sheet closes), the SDK behind it. Each of those checks `removed`.
    /// This only ever turns something that would be asked into nothing
    /// asked; what already happened (a form on screen, an SDK that started)
    /// stays, and the shared UI stops drawing the banner for an owner.
    func adsRemovedOnMain() {
        guard !removed else { return }
        removed = true
        log.info("ads removed: nothing more is asked, and the ad SDK stays off")
        // A request still out has nobody left to answer to: the `gather`
        // callers go on now, as they do at once for an owner at launch.
        // Settled already, they are told the answer changed.
        if phase == .inFlight { settle() } else { notifyListeners() }
    }

    /// Whether a banner may show: Google's own gate, which UMP keeps across
    /// launches (so the slot is sized before this launch's request returns).
    /// True for someone who refused consent or opted out: they get ads
    /// without the advertising id, and no tracking prompt.
    ///
    /// False once this launch has settled with no answer from Google
    /// (`consentUnreachable`), whatever an earlier launch stored. No ad
    /// loads on such a launch, and the slot used to stay reserved for one:
    /// someone who had answered on an earlier launch and opened the app
    /// offline saw an empty strip where the banner goes
    /// (just-my-weather-d60r). It comes back when a retry gets its answer.
    func canRequestAds() -> Bool { consentAllowsAds() && !consentUnreachable() }

    private func consentAllowsAds() -> Bool {
        configured && !removed && consent.canRequestAds
    }

    /// Apple's tracking question has an answer (allowed, denied, or
    /// restricted by the device), so nothing can ask it again.
    private var trackingAnswered: Bool { tracking.answered }

    /// Whether Google's answer leaves Apple's question open to ask
    /// (AdsRules.mayAskToTrack; this reads what UMP stored).
    private func mayAskToTrack() -> Bool {
        guard configured else { return false }
        let stored = consent.stored
        return AdsRules.mayAskToTrack(
            consentAllowsAds: consentAllowsAds(),
            answeredThisLaunch: answered,
            consent: consentState(),
            purposeConsents: stored.purposeConsents,
            vendorConsents: stored.vendorConsents,
            usOptedOut: AdsRules.usOptedOut(gppString: stored.gppString, sectionIds: stored.gppSectionIds)
        )
    }

    /// Which consent regime Google says applies and how far along it is,
    /// from UMP's status and the TCF key it writes. The status alone does
    /// not say which regime: it reads "required" and then "obtained" for
    /// the EEA consent form and for an IDFA explainer message alike.
    private func consentState() -> AdsRules.ConsentState {
        AdsRules.consentState(status: consent.status, gdprApplies: consent.stored.gdprApplies)
    }

    /// This launch has settled with no answer from Google: the request
    /// failed or timed out, or its form never showed. There are no ads
    /// until an answer comes, and Settings says so (the shared
    /// ConsentUnreachableNote) where it would otherwise say only "No ads
    /// for now".
    func consentUnreachable() -> Bool {
        configured && !removed && phase == .settled && !answered
    }

    /// A "Privacy choices" entry is owed wherever Google says so: the TCF
    /// regions (to change or withdraw consent) and the US states with an
    /// opt-out. Known once this launch's request has returned.
    func privacyOptionsRequired() -> Bool {
        configured && consent.privacyOptionsRequired
    }

    func showPrivacyOptions(host: UIViewController, done: @escaping () -> Void) {
        guard configured else { return done() }
        log.info("privacy options: opening")
        consent.presentPrivacyOptions(from: host) { [weak self] error in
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

    /// The anchored adaptive banner's height for this width (50 to 60
    /// points on a phone), or nothing where no banner may show.
    func bannerHeight(widthPoints: Double) -> Double {
        canRequestAds() ? network.bannerHeight(widthPoints: widthPoints) : 0
    }

    func makeBanner(widthPoints: Double, host: UIViewController) -> UIView {
        let banner = network.makeBanner(widthPoints: widthPoints, unitID: bannerUnitID, host: host)
        banners.add(banner)
        if sdkStarted, !removed { network.load(banner) }
        return banner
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
        schedule(seconds, item)
    }

    /// Google has said which messages apply (or could not). With a form due
    /// it loads and shows now; `formDone` runs when it closes, or at once
    /// where none is due.
    private func consentInfoUpdated(error: Error?, host: UIViewController) {
        // An answer that comes back for an owner: no form, no retry, and
        // nothing after it (adsRemoved settled the request already).
        guard !removed else { return }
        if let error {
            // No answer on this launch: no form, no tracking prompt, no ads
            // (`answered` stays false), whatever an earlier launch stored.
            log.error("consent: request failed: \(error.localizedDescription, privacy: .public)")
            retryRequestOnNextActivation()
            return formDone(answeredNow: false)
        }
        log.info("consent: updated. \(self.consentSummary(), privacy: .public)")
        // The user reads a form for as long as they like, so the offline
        // timeout goes. A form that never arrives must not hold the launch
        // either: a minute on, with nothing on screen, the request settles.
        timeout?.cancel()
        timeout = nil
        if consentState() == .formDue {
            let item = DispatchWorkItem { [weak self, weak host] in
                guard let self, host?.presentedViewController == nil else { return }
                self.log.info("consent: the form has not shown after 60 s; settling without it")
                // Still no answer, so Settings says the app tries again on
                // each return to it: arm that, as for a request that failed.
                // (If the form does show after all, its answer comes first
                // and the retry finds nothing left to ask.)
                self.retryRequestOnNextActivation()
                self.settle()
            }
            timeout = item
            schedule(60, item)
        }
        consent.presentFormIfRequired(from: host) { [weak self] formError in
            guard let self else { return }
            if let formError {
                self.log.error("consent: form failed: \(formError.localizedDescription, privacy: .public)")
            }
            self.log.info("consent: form step done. \(self.consentSummary(), privacy: .public)")
            // A form that was due and could not load or show has no answer
            // in it. Taking that for one left the launch with no ads, no
            // retry and nothing in Settings to say why (canRequestAds was
            // still false, and only a request that failed armed the retry;
            // just-my-weather-d60r). It is a launch Google did not answer
            // on: no prompt, no SDK, and the request runs again on the next
            // activation, form included.
            if formError != nil, self.consentState() == .formDue {
                self.retryRequestOnNextActivation()
                return self.formDone(answeredNow: false)
            }
            self.formDone(answeredNow: true)
        }
    }

    /// Google did not answer: no network, or its service out of reach
    /// (seen on a phone behind a VPN, 2026-11-29), or a form that was due
    /// and never showed. Nothing asked again
    /// until the next cold launch, so that whole session had no ads and no
    /// way to get them. Now the request runs again the next time the app
    /// comes to the front, once per activation for as long as there is no
    /// answer. Its answer goes down the path of one that arrived after the
    /// offline timeout (formDone): the form if one is due, then Apple's
    /// question where the answer allows it, then the SDK. So the order is
    /// the launch's own, only later.
    ///
    /// An activation that cannot ask passes the turn to the next one
    /// rather than ending the retries for the life of the process: with no
    /// host left to show a form over, or with something already on screen
    /// over the host. That something may be the consent form itself,
    /// arriving late, and a second request beside it would be two answers
    /// racing for one form.
    private func retryRequestOnNextActivation() {
        guard !retryArmed else { return }
        retryArmed = true
        activity.onNextActivation { [weak self] in
            guard let self else { return }
            self.retryArmed = false
            guard !self.removed, !self.answered else { return }
            guard let host = self.gatherHost, host.presentedViewController == nil else {
                self.log.info("consent: no answer yet, and nowhere to show a form now; waiting for the next activation")
                return self.retryRequestOnNextActivation()
            }
            self.log.info("consent: no answer yet on this launch; asking again")
            self.consent.requestUpdate { [weak self] error in
                self?.consentInfoUpdated(error: error, host: host)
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
        let stored = consent.stored
        let gdpr = stored.gdprApplies.map(String.init) ?? "unset"
        let purposes = stored.purposeConsents ?? "unset"
        let sid = stored.gppSectionIds ?? "unset"
        let gpp = stored.gppString ?? "unset"
        return "status=\(consent.status) privacyOptions=\(consent.privacyOptionsStatus)"
            + " canRequestAds=\(consent.canRequestAds) gdprApplies=\(gdpr) purposes=\(purposes)"
            + " gppSid=\(sid) gpp=\(gpp)"
    }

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
        guard !removed, answered, consentAllowsAds() else { return then() }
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
        guard !removed, !trackingAnswered, !askCameBackOpen, mayAskToTrack() else { return then() }
        guard activity.isActive else {
            log.info("att: app not active; asking once it is")
            activity.onNextActivation { [weak self] in self?.askToTrack(then: then) }
            return
        }
        log.info("att: asking")
        tracking.request { [weak self] status in
            guard let self else { return }
            self.log.info("att: answered, status=\(status)")
            if !self.trackingAnswered { self.retryAskOnNextActivation() }
            then()
        }
    }

    /// iOS returned from the request with the question still open: it could
    /// not show the prompt (seen when something else held the screen). The
    /// next time the app becomes active the decision runs again, once per
    /// failed ask.
    private func retryAskOnNextActivation() {
        log.info("att: came back still open; trying again on the next activation")
        askCameBackOpen = true
        activity.onNextActivation { [weak self] in
            guard let self else { return }
            self.askCameBackOpen = false
            self.startAdsIfAllowed { [weak self] in self?.notifyListeners() }
        }
    }

    /// The one place the ad SDK starts and a waiting banner is asked to
    /// load. Its callers have checked that Google answered on this launch
    /// and allows ads; Apple's question was asked first where it may be.
    private func startSDK() {
        // Not for an owner: the question parked before a purchase comes
        // back through here unasked.
        guard !removed, !sdkStarted else { return }
        sdkStarted = true
        log.info("admob: starting; loading \(self.banners.count) banner(s)")
        network.start()
        banners.allObjects.forEach { network.load($0) }
    }
}
