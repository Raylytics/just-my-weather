import UIKit
import XCTest
@testable import JustMyWeather

/// The ORDER AdsService keeps: Google's consent answer, then Apple's
/// tracking question where that answer allows it, then the ad SDK. Three of
/// four App Review rejections were about this order (docs/APP_REVIEW.md),
/// and until these tests it was checked only on a simulator
/// (scripts/ios/check-consent-paths.sh) and by reading.
///
/// Google, Apple, the app's active state and the clock are fakes behind the
/// protocols in AdsSeams.swift. Each fake holds the completion it was given
/// until the test answers it, as the real ones answer later and on the main
/// queue, and writes what it was asked to one shared list, so a test reads
/// as the sequence it expects. The decisions themselves (who may be asked)
/// are AdsRules', covered by AdsRulesTests; here they are inputs.
final class AdsServiceTests: XCTestCase {
    // MARK: Fakes

    /// What the service asked of the outside world, in order.
    private final class Recorder {
        var events: [String] = []
    }

    private final class FakeConsent: ConsentPlatform {
        let recorder: Recorder
        var canRequestAds = false
        var status = 0
        var privacyOptionsStatus = 0
        var privacyOptionsRequired = false
        var stored = StoredConsent()
        var updateDone: ((Error?) -> Void)?
        var formDone: ((Error?) -> Void)?
        var privacyOptionsDone: ((Error?) -> Void)?

        init(_ recorder: Recorder) { self.recorder = recorder }

        func requestUpdate(done: @escaping (Error?) -> Void) {
            recorder.events.append("consent request")
            updateDone = done
        }

        func presentFormIfRequired(from host: UIViewController, done: @escaping (Error?) -> Void) {
            recorder.events.append("form step")
            formDone = done
        }

        func presentPrivacyOptions(from host: UIViewController, done: @escaping (Error?) -> Void) {
            recorder.events.append("privacy options")
            privacyOptionsDone = done
        }
    }

    private final class FakeTracking: TrackingPrompt {
        let recorder: Recorder
        var answered = false
        var requestDone: ((UInt) -> Void)?

        init(_ recorder: Recorder) { self.recorder = recorder }

        func request(done: @escaping (UInt) -> Void) {
            recorder.events.append("tracking prompt")
            requestDone = done
        }
    }

    private final class FakeNetwork: AdNetwork {
        let recorder: Recorder
        init(_ recorder: Recorder) { self.recorder = recorder }

        func start() { recorder.events.append("sdk start") }
        func bannerHeight(widthPoints: Double) -> Double { 50 }
        func makeBanner(widthPoints: Double, unitID: String, host: UIViewController) -> UIView { UIView() }
        func load(_ banner: UIView) { recorder.events.append("banner load") }
    }

    private final class FakeActivity: AppActivity {
        var isActive = true
        private var waiting: [() -> Void] = []

        func onNextActivation(_ run: @escaping () -> Void) { waiting.append(run) }

        /// The app comes to the front: everything waiting runs once.
        func activate() {
            isActive = true
            let run = waiting
            waiting.removeAll()
            run.forEach { $0() }
        }
    }

    private struct NoNetwork: Error {}

    /// A host with something presented over it, without a window to present in.
    private final class CoveredHost: UIViewController {
        var cover: UIViewController?
        override var presentedViewController: UIViewController? { cover }
    }

    // MARK: Fixture

    private var recorder: Recorder!
    private var consent: FakeConsent!
    private var tracking: FakeTracking!
    private var network: FakeNetwork!
    private var activity: FakeActivity!
    private var scheduled: [(seconds: Double, work: DispatchWorkItem)] = []
    private var host: UIViewController!
    /// How often the `gather` caller was told the state settled or changed.
    private var told = 0
    /// Kept so the weak banner table has something to hold.
    private var keptBanners: [UIView] = []

    override func setUp() {
        super.setUp()
        recorder = Recorder()
        consent = FakeConsent(recorder)
        tracking = FakeTracking(recorder)
        network = FakeNetwork(recorder)
        activity = FakeActivity()
        scheduled = []
        host = UIViewController()
        told = 0
        keptBanners = []
    }

    private func makeService(appID: String = "ca-app-pub-1~2", bannerUnitID: String = "ca-app-pub-1/3") -> AdsService {
        AdsService(
            appID: appID,
            bannerUnitID: bannerUnitID,
            consent: consent,
            tracking: tracking,
            network: network,
            activity: activity,
            schedule: { [unowned self] seconds, work in self.scheduled.append((seconds, work)) }
        )
    }

    private func gather(_ service: AdsService) {
        service.gatherOnMain(host: host) { [unowned self] in self.told += 1 }
    }

    /// The clock reaches every timer armed for [seconds]; a cancelled one
    /// does nothing, as on the real queue.
    private func fireTimers(_ seconds: Double) {
        scheduled.filter { $0.seconds == seconds && !$0.work.isCancelled }.forEach { $0.work.perform() }
    }

    // What UMP reports in each situation (seen on the simulator, 2026-12-17;
    // docs/APP_REVIEW.md has the table).

    /// A place with no consent form: Apple's question is the only one.
    private func googleSaysNoFormApplies() {
        consent.status = 2
        consent.canRequestAds = true
        consent.stored = StoredConsent()
    }

    /// The EEA, before the form is answered.
    private func googleSaysAFormIsDue() {
        consent.status = 1
        consent.canRequestAds = false
        consent.stored = StoredConsent(gdprApplies: 1)
    }

    /// "Consent" on the form.
    private func userConsentsOnTheForm() {
        consent.status = 3
        consent.canRequestAds = true
        consent.stored = StoredConsent(gdprApplies: 1, purposeConsents: "11111111111", vendorConsents: "0101")
    }

    /// "Do not consent": ads may still run, without the advertising id.
    private func userRefusesOnTheForm() {
        consent.status = 3
        consent.canRequestAds = true
        consent.stored = StoredConsent(gdprApplies: 1, purposeConsents: "00000000000", vendorConsents: "0000")
    }

    private func userAnswersTheTrackingPrompt(allowed: Bool = false) {
        tracking.answered = true
        tracking.requestDone?(allowed ? 3 : 2)
    }

    // MARK: Before Google answers

    func testBeforeGoogleAnswersNothingIsAskedAndNoSdkStarts() {
        // What an earlier launch stored says ads may run. It may be stale,
        // and it cannot say whether a form is about to show.
        googleSaysNoFormApplies()
        let service = makeService()

        gather(service)
        keptBanners.append(service.makeBanner(widthPoints: 390, host: host))

        XCTAssertEqual(recorder.events, ["consent request"])
        XCTAssertEqual(told, 0, "the caller waits for the answer")
        XCTAssertEqual(scheduled.map { $0.seconds }, [15], "with the offline timeout armed")
    }

    func testWithoutIdsNothingRunsAtAll() {
        googleSaysNoFormApplies()
        let service = makeService(appID: "", bannerUnitID: "")

        gather(service)

        XCTAssertEqual(recorder.events, [])
        XCTAssertEqual(told, 1, "settled at once: there is nothing to wait for")
        XCTAssertFalse(service.canRequestAds())
        XCTAssertEqual(service.bannerHeight(widthPoints: 390), 0)
    }

    func testASecondGatherWaitsOnTheSameRequest() {
        let service = makeService()
        gather(service)
        gather(service)
        XCTAssertEqual(recorder.events, ["consent request"])

        googleSaysNoFormApplies()
        tracking.answered = true
        consent.updateDone?(nil)
        consent.formDone?(nil)

        XCTAssertEqual(told, 2, "both callers are told")
        gather(service)
        XCTAssertEqual(told, 3, "and a caller after it settled is told at once")
        XCTAssertEqual(recorder.events.filter { $0 == "consent request" }.count, 1)
    }

    // MARK: Where no form applies

    func testWhereNoFormAppliesTheQuestionIsAskedThenTheSdkStarts() {
        let service = makeService()
        gather(service)
        keptBanners.append(service.makeBanner(widthPoints: 390, host: host))

        googleSaysNoFormApplies()
        consent.updateDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "form step"], "nothing is asked while the form step is open")

        consent.formDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "form step", "tracking prompt"])
        XCTAssertEqual(told, 0, "the caller is told once the prompt has its answer")

        userAnswersTheTrackingPrompt()
        XCTAssertEqual(
            recorder.events,
            ["consent request", "form step", "tracking prompt", "sdk start", "banner load"],
            "the SDK starts after the answer, and the waiting banner loads after the SDK"
        )
        XCTAssertEqual(told, 1)
    }

    func testABannerMadeAfterTheSdkStartedLoadsAtOnce() {
        let service = makeService()
        gather(service)
        googleSaysNoFormApplies()
        tracking.answered = true
        consent.updateDone?(nil)
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events.last, "sdk start")

        keptBanners.append(service.makeBanner(widthPoints: 390, host: host))
        XCTAssertEqual(recorder.events.last, "banner load")
    }

    func testAUsOptOutIsNotFollowedByTheQuestion() {
        let service = makeService()
        gather(service)
        googleSaysNoFormApplies()
        // A state section on file: AdsRules reads every doubt as an opt-out.
        consent.stored = StoredConsent(gppString: "DBABLA~BVQqAAAAAgA", gppSectionIds: "8")
        consent.updateDone?(nil)
        consent.formDone?(nil)

        XCTAssertEqual(recorder.events, ["consent request", "form step", "sdk start"])
        XCTAssertEqual(told, 1)
    }

    /// Refused on the EEA form on an earlier launch, and now where Google
    /// says no form applies: the refusal is still stored, and nothing may
    /// ask after it. [status] is UMP's: 2 nothing required, 3 obtained.
    private func aRefusalStoredFromAnotherRegionIsNotFollowedByTheQuestion(status: Int) {
        let service = makeService()
        gather(service)
        consent.status = status
        consent.canRequestAds = true
        consent.stored = StoredConsent(gdprApplies: 0, purposeConsents: "00000000000", vendorConsents: "0000")
        consent.updateDone?(nil)
        consent.formDone?(nil)

        XCTAssertEqual(
            recorder.events,
            ["consent request", "form step", "sdk start"],
            "5.1.1(iv): no prompt after a stored no; ads still run"
        )
        XCTAssertEqual(told, 1)
    }

    func testARefusalStoredFromAnotherRegionIsNotFollowedByTheQuestion() {
        aRefusalStoredFromAnotherRegionIsNotFollowedByTheQuestion(status: 2)
    }

    func testARefusalStoredFromAnotherRegionIsNotFollowedByTheQuestionWhenTheStatusReadsObtained() {
        aRefusalStoredFromAnotherRegionIsNotFollowedByTheQuestion(status: 3)
    }

    /// The same move by someone who consented on the form: still asked.
    func testConsentStoredFromAnotherRegionLeavesTheQuestionOpen() {
        let service = makeService()
        gather(service)
        consent.status = 2
        consent.canRequestAds = true
        consent.stored = StoredConsent(gdprApplies: 0, purposeConsents: "11111111111", vendorConsents: "0101")
        consent.updateDone?(nil)
        consent.formDone?(nil)

        XCTAssertEqual(recorder.events, ["consent request", "form step", "tracking prompt"])
    }

    func testWhenGoogleAskedTheQuestionItselfTheAppDoesNotAskAgain() {
        // An IDFA explainer published in AdMob: UMP shows it and Apple's
        // prompt inside the form step, so the answer is there when it ends.
        let service = makeService()
        gather(service)
        googleSaysNoFormApplies()
        consent.updateDone?(nil)
        tracking.answered = true
        consent.formDone?(nil)

        XCTAssertEqual(recorder.events, ["consent request", "form step", "sdk start"])
    }

    // MARK: The consent form

    func testARefusalOnTheFormIsNotFollowedByTheQuestionAndAdsStillRun() {
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "form step"])

        userRefusesOnTheForm()
        consent.formDone?(nil)

        XCTAssertEqual(recorder.events, ["consent request", "form step", "sdk start"], "5.1.1(iv): no prompt after a no")
        XCTAssertEqual(told, 1)
        XCTAssertTrue(service.canRequestAds(), "a refuser gets ads without the advertising id")
    }

    func testConsentOnTheFormIsFollowedByTheQuestionThenTheSdk() {
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        userConsentsOnTheForm()
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "form step", "tracking prompt"])

        userAnswersTheTrackingPrompt(allowed: true)
        XCTAssertEqual(recorder.events, ["consent request", "form step", "tracking prompt", "sdk start"])
    }

    func testAFormThatNeverShowsSettlesAfterAMinuteWithoutAsking() {
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        XCTAssertEqual(scheduled.map { $0.seconds }, [15, 60])

        fireTimers(15)
        XCTAssertEqual(told, 0, "the offline timeout was cancelled when Google answered")

        fireTimers(60)
        XCTAssertEqual(told, 1)
        XCTAssertEqual(recorder.events, ["consent request", "form step"], "no answer on the form: no prompt, no SDK")
        XCTAssertTrue(service.consentUnreachable(), "Settings says why there are no ads")

        // The form does arrive, late, and is answered with a yes.
        userConsentsOnTheForm()
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "form step", "tracking prompt"])
    }

    func testAFormThatNeverShowsIsAskedForAgainWhenTheAppComesBackToTheFront() {
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        fireTimers(60)
        XCTAssertTrue(service.consentUnreachable())

        // Settings says "It tries again each time you come back to the app".
        activity.activate()
        XCTAssertEqual(recorder.events, ["consent request", "form step", "consent request"])

        consent.updateDone?(nil)
        userRefusesOnTheForm()
        consent.formDone?(nil)
        XCTAssertEqual(
            recorder.events,
            ["consent request", "form step", "consent request", "form step", "sdk start"],
            "the second form's answer follows the launch's own rules"
        )
        XCTAssertFalse(service.consentUnreachable())
    }

    func testAFormThatFailsIsNotAnAnswerAndIsTriedAgain() {
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)

        // The form was due and could not load: nobody answered anything.
        consent.formDone?(NoNetwork())
        XCTAssertEqual(recorder.events, ["consent request", "form step"])
        XCTAssertEqual(told, 1, "the caller is not left waiting")
        XCTAssertTrue(service.consentUnreachable(), "not the plain 'No ads for now': there is something to retry")
        XCTAssertFalse(service.canRequestAds())

        activity.activate()
        XCTAssertEqual(recorder.events, ["consent request", "form step", "consent request"])

        consent.updateDone?(nil)
        userConsentsOnTheForm()
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events.suffix(2), ["form step", "tracking prompt"])
        userAnswersTheTrackingPrompt(allowed: true)
        XCTAssertEqual(recorder.events.last, "sdk start")
        XCTAssertFalse(service.consentUnreachable())
    }

    func testAnErrorFromTheFormStepWhereNoFormIsDueLeavesGooglesAnswerStanding() {
        let service = makeService()
        gather(service)
        googleSaysNoFormApplies()
        consent.updateDone?(nil)

        consent.formDone?(NoNetwork())

        XCTAssertEqual(recorder.events, ["consent request", "form step", "tracking prompt"])
        XCTAssertFalse(service.consentUnreachable())
        activity.activate()
        XCTAssertEqual(recorder.events.filter { $0 == "consent request" }.count, 1, "answered: nothing to try again")
    }

    // MARK: No answer from Google

    func testAFailedRequestAsksNothingAndStartsNothing() {
        // An earlier launch stored a yes. This launch got no answer, so
        // that yes may not start the prompt or the SDK (0.4.2 (4)).
        userConsentsOnTheForm()
        let service = makeService()
        gather(service)

        consent.updateDone?(NoNetwork())

        XCTAssertEqual(recorder.events, ["consent request"])
        XCTAssertEqual(told, 1, "the caller is not left waiting")
    }

    func testALaunchWithNoAnswerGivesUpTheBannerSlotUntilARetryIsAnswered() {
        // An earlier launch stored a yes, so Google's own gate is open
        // before this launch's request returns: the slot is sized for it.
        userConsentsOnTheForm()
        tracking.answered = true
        let service = makeService()
        gather(service)
        XCTAssertTrue(service.canRequestAds())
        XCTAssertEqual(service.bannerHeight(widthPoints: 393), 50)

        // No answer on this launch: no ad will load, so no empty strip.
        consent.updateDone?(NoNetwork())
        XCTAssertFalse(service.canRequestAds())
        XCTAssertEqual(service.bannerHeight(widthPoints: 393), 0)
        XCTAssertEqual(told, 1, "the caller is told, and reads that")

        // The user comes back with a network: the slot and the banner return.
        activity.activate()
        consent.updateDone?(nil)
        consent.formDone?(nil)
        XCTAssertTrue(service.canRequestAds())
        XCTAssertEqual(service.bannerHeight(widthPoints: 393), 50)
        XCTAssertEqual(recorder.events.last, "sdk start")
        XCTAssertEqual(told, 2)
    }

    func testTheOfflineTimeoutSettlesWithoutAsking() {
        userConsentsOnTheForm()
        let service = makeService()
        gather(service)

        fireTimers(15)

        XCTAssertEqual(recorder.events, ["consent request"])
        XCTAssertEqual(told, 1)
    }

    func testAnAnswerAfterTheTimeoutStillFollowsTheRules() {
        let service = makeService()
        gather(service)
        fireTimers(15)
        XCTAssertEqual(told, 1)

        // The request comes back after all: a place with no form.
        googleSaysNoFormApplies()
        consent.updateDone?(nil)
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "form step", "tracking prompt"])

        userAnswersTheTrackingPrompt()
        XCTAssertEqual(recorder.events, ["consent request", "form step", "tracking prompt", "sdk start"])
        XCTAssertEqual(told, 2, "the caller is told again: the answer changed what may show")
    }

    func testARefusalThatArrivesAfterTheTimeoutIsNotFollowedByTheQuestion() {
        let service = makeService()
        gather(service)
        fireTimers(15)

        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        userRefusesOnTheForm()
        consent.formDone?(nil)

        XCTAssertEqual(recorder.events, ["consent request", "form step", "sdk start"])
    }

    // MARK: A request that failed is tried again

    func testAFailedRequestIsTriedAgainWhenTheAppComesBackToTheFront() {
        let service = makeService()
        gather(service)
        XCTAssertFalse(service.consentUnreachable(), "still asking is not unreachable")

        consent.updateDone?(NoNetwork())
        XCTAssertEqual(recorder.events, ["consent request"])
        XCTAssertTrue(service.consentUnreachable(), "Settings says why there are no ads")
        XCTAssertEqual(told, 1)

        // The user leaves, the network returns, they come back.
        activity.activate()
        XCTAssertEqual(recorder.events, ["consent request", "consent request"])

        // The answer follows the launch's own order: form step, Apple's
        // question where allowed, then the SDK.
        googleSaysNoFormApplies()
        consent.updateDone?(nil)
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "consent request", "form step", "tracking prompt"])
        userAnswersTheTrackingPrompt()
        XCTAssertEqual(recorder.events.last, "sdk start")
        XCTAssertFalse(service.consentUnreachable())
        XCTAssertEqual(told, 2, "the caller re-reads the state the answer left")
    }

    func testARefusalOnTheFormOfARetriedRequestIsNotFollowedByTheQuestion() {
        let service = makeService()
        gather(service)
        consent.updateDone?(NoNetwork())
        activity.activate()

        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        userRefusesOnTheForm()
        consent.formDone?(nil)

        XCTAssertEqual(recorder.events, ["consent request", "consent request", "form step", "sdk start"])
    }

    func testEachFailureWaitsForItsOwnActivation() {
        let service = makeService()
        gather(service)
        consent.updateDone?(NoNetwork())

        activity.activate()
        XCTAssertEqual(recorder.events.count, 2)
        activity.activate()
        XCTAssertEqual(recorder.events.count, 2, "one request at a time: the second is still out")

        consent.updateDone?(NoNetwork())
        XCTAssertEqual(recorder.events.count, 2, "a failure does not ask again by itself")
        XCTAssertTrue(service.consentUnreachable())

        activity.activate()
        XCTAssertEqual(recorder.events, ["consent request", "consent request", "consent request"])
    }

    func testOnceGoogleHasAnsweredNothingAsksItAgain() {
        // A retry is armed (the form did not show for a minute) and then
        // the answer arrives before the app is next in front. Without a
        // retry armed this would prove nothing: it is the armed one that
        // has to find the answer there and stand down.
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        fireTimers(60)
        userRefusesOnTheForm()
        consent.formDone?(nil)
        let before = recorder.events
        XCTAssertEqual(before, ["consent request", "form step", "sdk start"])

        activity.activate()

        XCTAssertEqual(recorder.events, before)
        XCTAssertFalse(service.consentUnreachable())
    }

    func testAfterARetryIsAnsweredNothingAsksAgain() {
        // The same on the retried request: its form does not show for a
        // minute either, which arms another retry, and then it is answered.
        let service = makeService()
        gather(service)
        consent.updateDone?(NoNetwork())
        activity.activate()
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        fireTimers(60)
        userRefusesOnTheForm()
        consent.formDone?(nil)
        let before = recorder.events
        XCTAssertEqual(before, ["consent request", "consent request", "form step", "sdk start"])

        activity.activate()

        XCTAssertEqual(recorder.events, before)
    }

    func testARetryWaitsWhileSomethingIsOnScreenOverTheHost() {
        let covered = CoveredHost()
        host = covered
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        fireTimers(60)

        // The form arrives late and is being read when the app comes back
        // to the front: no second request beside it.
        covered.cover = UIViewController()
        activity.activate()
        XCTAssertEqual(recorder.events, ["consent request", "form step"])

        // It closed without an answer: the next activation asks.
        covered.cover = nil
        activity.activate()
        XCTAssertEqual(recorder.events, ["consent request", "form step", "consent request"])
    }

    func testARetryWithNoHostLeftWaitsForOneAndThenAsks() {
        let service = makeService()
        gather(service)
        consent.updateDone?(NoNetwork())
        // The controller `gather` was given goes away (the service holds
        // it weakly; the fake's stored callback was the other holder).
        consent.updateDone = nil
        host = nil

        activity.activate()
        XCTAssertEqual(recorder.events, ["consent request"], "no form could be shown: not asked now")

        // A later `gather` brings a new one, and the next activation asks.
        host = UIViewController()
        gather(service)
        activity.activate()
        XCTAssertEqual(recorder.events, ["consent request", "consent request"])
    }

    func testTheOfflineTimeoutAloneIsUnreachableAndDoesNotAskTwice() {
        let service = makeService()
        gather(service)
        fireTimers(15)
        XCTAssertTrue(service.consentUnreachable())

        // The first request is still out: a second one beside it would be
        // two answers racing for the same form.
        activity.activate()
        XCTAssertEqual(recorder.events, ["consent request"])
    }

    func testWithoutIdsNothingIsUnreachable() {
        let service = makeService(appID: "", bannerUnitID: "")
        gather(service)
        XCTAssertFalse(service.consentUnreachable())
    }

    // MARK: Asking only while the app is in front

    func testAnInactiveAppWaitsForActivationBeforeAskingAndTheSdkWaitsWithIt() {
        let service = makeService()
        gather(service)
        googleSaysNoFormApplies()
        activity.isActive = false
        consent.updateDone?(nil)
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "form step"], "iOS would answer for the user without showing it")

        activity.activate()
        XCTAssertEqual(recorder.events, ["consent request", "form step", "tracking prompt"])

        userAnswersTheTrackingPrompt()
        XCTAssertEqual(recorder.events.last, "sdk start")
        XCTAssertEqual(told, 1)
    }

    func testAChoiceWithdrawnWhileWaitingForActivationIsNotFollowedByTheQuestion() {
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        userConsentsOnTheForm()
        activity.isActive = false
        consent.formDone?(nil)

        userRefusesOnTheForm()
        activity.activate()

        XCTAssertEqual(recorder.events, ["consent request", "form step", "sdk start"])
    }

    func testAnAskThatIosCouldNotShowIsTriedAgainOnTheNextActivation() {
        let service = makeService()
        gather(service)
        googleSaysNoFormApplies()
        consent.updateDone?(nil)
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events.last, "tracking prompt")

        // iOS returns with the question still open: it did not show it.
        tracking.requestDone?(0)
        XCTAssertEqual(recorder.events, ["consent request", "form step", "tracking prompt", "sdk start"])

        // Nothing asks again until the app is next in front.
        let privacyDone = expectation(description: "privacy options closed")
        service.showPrivacyOptions(host: host) { privacyDone.fulfill() }
        consent.privacyOptionsDone?(nil)
        wait(for: [privacyDone], timeout: 1)
        XCTAssertEqual(recorder.events.filter { $0 == "tracking prompt" }.count, 1)

        activity.activate()
        XCTAssertEqual(recorder.events.filter { $0 == "tracking prompt" }.count, 2)
        userAnswersTheTrackingPrompt()
        XCTAssertEqual(recorder.events.filter { $0 == "sdk start" }.count, 1, "the SDK starts once")

        activity.activate()
        XCTAssertEqual(recorder.events.filter { $0 == "tracking prompt" }.count, 2, "answered: nothing asks again")
    }

    // MARK: Remove Ads bought after the sequence started

    func testAfterRemoveAdsAFailedRequestIsNotTriedAgain() {
        let service = makeService()
        gather(service)
        consent.updateDone?(NoNetwork())
        XCTAssertTrue(service.consentUnreachable())

        // The row is offered while Google is out of reach; the user buys.
        service.adsRemovedOnMain()
        XCTAssertFalse(service.consentUnreachable(), "an owner is not waiting for an answer")

        activity.activate()
        XCTAssertEqual(recorder.events, ["consent request"], "no second request, so no form over \"Ads removed\"")
    }

    func testAfterRemoveAdsAnAnswerThatArrivesLateShowsNoFormAndAsksNothing() {
        let service = makeService()
        gather(service)
        fireTimers(15)
        service.adsRemovedOnMain()

        // The first request comes back after all, from the EEA.
        googleSaysAFormIsDue()
        consent.updateDone?(nil)

        XCTAssertEqual(recorder.events, ["consent request"])
        XCTAssertFalse(service.canRequestAds())
    }

    func testRemoveAdsWhileTheRequestIsOutLetsTheCallerGoOn() {
        let service = makeService()
        gather(service)
        XCTAssertEqual(told, 0)

        service.adsRemovedOnMain()
        XCTAssertEqual(told, 1, "as for an owner at launch: nobody waits on the consent platform")

        googleSaysNoFormApplies()
        consent.updateDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request"])
    }

    func testAfterRemoveAdsAParkedQuestionIsNotAsked() {
        // No form applies, and the answer lands while the purchase sheet
        // has the screen: the question waits for the app to be in front.
        let service = makeService()
        gather(service)
        googleSaysNoFormApplies()
        activity.isActive = false
        consent.updateDone?(nil)
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "form step"])

        service.adsRemovedOnMain()
        activity.activate()

        XCTAssertEqual(recorder.events, ["consent request", "form step"], "no prompt right after the purchase, and no SDK")
    }

    func testAfterRemoveAdsAQuestionIosCouldNotShowIsNotAskedAgain() {
        let service = makeService()
        gather(service)
        googleSaysNoFormApplies()
        consent.updateDone?(nil)
        consent.formDone?(nil)
        tracking.requestDone?(0)
        XCTAssertEqual(recorder.events, ["consent request", "form step", "tracking prompt", "sdk start"])

        service.adsRemovedOnMain()
        activity.activate()

        XCTAssertEqual(recorder.events.filter { $0 == "tracking prompt" }.count, 1)
    }

    func testAfterRemoveAdsAFormStillOnScreenIsFollowedByNothing() {
        // A reinstalled owner whose store answer came after the form went up.
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "form step"])

        service.adsRemovedOnMain()
        XCTAssertEqual(told, 1)
        userConsentsOnTheForm()
        consent.formDone?(nil)

        XCTAssertEqual(recorder.events, ["consent request", "form step"], "no question and no SDK after the form")
    }

    func testAfterRemoveAdsPrivacyChoicesIsFollowedByNothing() {
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        userRefusesOnTheForm()
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "form step", "sdk start"])

        service.adsRemovedOnMain()
        XCTAssertEqual(service.bannerHeight(widthPoints: 390), 0, "no slot for a banner")
        let closed = expectation(description: "privacy options closed")
        service.showPrivacyOptions(host: host) { closed.fulfill() }
        userConsentsOnTheForm()
        consent.privacyOptionsDone?(nil)
        wait(for: [closed], timeout: 1)

        XCTAssertFalse(recorder.events.contains("tracking prompt"))
        // A banner made now is not asked to load.
        keptBanners.append(service.makeBanner(widthPoints: 390, host: host))
        XCTAssertFalse(recorder.events.contains("banner load"))
    }

    func testAnOwnerAtLaunchNeverReachesTheConsentPlatform() {
        let service = makeService()
        service.adsRemovedOnMain()

        gather(service)

        XCTAssertEqual(recorder.events, [])
        XCTAssertEqual(told, 1)
        XCTAssertFalse(service.consentUnreachable())
    }

    // MARK: Privacy choices

    func testConsentGivenLaterInPrivacyChoicesIsFollowedByTheQuestion() {
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        userRefusesOnTheForm()
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events, ["consent request", "form step", "sdk start"])
        XCTAssertEqual(told, 1)

        var closed = 0
        service.showPrivacyOptions(host: host) { closed += 1 }
        userConsentsOnTheForm()
        consent.privacyOptionsDone?(nil)
        XCTAssertEqual(recorder.events.suffix(2), ["privacy options", "tracking prompt"])
        XCTAssertEqual(closed, 0, "the caller hears once the prompt has its answer")

        userAnswersTheTrackingPrompt(allowed: true)
        XCTAssertEqual(closed, 1)
        XCTAssertEqual(told, 2, "and the gather caller re-reads what may show")
        XCTAssertEqual(recorder.events.filter { $0 == "sdk start" }.count, 1)
    }

    func testARefusalInPrivacyChoicesAsksNothing() {
        // Apple's question is still open here (a refusal at launch means it
        // was never asked), so the form closing on another refusal is the
        // case that could wrongly ask. With the question answered already
        // nothing could ask whatever the rule said.
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        userRefusesOnTheForm()
        consent.formDone?(nil)
        XCTAssertFalse(tracking.answered)
        let before = recorder.events
        XCTAssertEqual(before, ["consent request", "form step", "sdk start"])

        var closed = 0
        service.showPrivacyOptions(host: host) { closed += 1 }
        userRefusesOnTheForm()
        consent.privacyOptionsDone?(nil)

        XCTAssertEqual(recorder.events, before + ["privacy options"], "5.1.1(iv): no prompt after a no")
        XCTAssertEqual(closed, 1)
    }

    func testConsentWithdrawnInPrivacyChoicesAsksNothingMore() {
        let service = makeService()
        gather(service)
        googleSaysAFormIsDue()
        consent.updateDone?(nil)
        userConsentsOnTheForm()
        consent.formDone?(nil)
        userAnswersTheTrackingPrompt(allowed: true)
        let before = recorder.events

        var closed = 0
        service.showPrivacyOptions(host: host) { closed += 1 }
        userRefusesOnTheForm()
        consent.privacyOptionsDone?(nil)

        XCTAssertEqual(recorder.events, before + ["privacy options"])
        XCTAssertEqual(closed, 1)
    }

    func testASecondTriggerWhileThePromptIsUpDoesNotAskAgain() {
        let service = makeService()
        gather(service)
        googleSaysNoFormApplies()
        consent.updateDone?(nil)
        consent.formDone?(nil)
        XCTAssertEqual(recorder.events.last, "tracking prompt")

        // Privacy choices closes while Apple's prompt is still up.
        var closed = 0
        service.showPrivacyOptions(host: host) { closed += 1 }
        consent.privacyOptionsDone?(nil)
        XCTAssertEqual(recorder.events.filter { $0 == "tracking prompt" }.count, 1)
        XCTAssertEqual(closed, 0, "it waits behind the prompt")

        userAnswersTheTrackingPrompt()
        XCTAssertEqual(recorder.events.filter { $0 == "tracking prompt" }.count, 1)
        XCTAssertEqual(recorder.events.filter { $0 == "sdk start" }.count, 1)
        XCTAssertEqual(closed, 1)
        XCTAssertEqual(told, 2, "once for the launch, once for the privacy options closing")
    }
}
