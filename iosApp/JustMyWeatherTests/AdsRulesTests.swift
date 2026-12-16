import XCTest
@testable import JustMyWeather

/// AdsService's decisions, with the SDK and UserDefaults values handed in as
/// plain data: no InMobi CMP, no Appodeal, no network. The seams that could
/// not be tested while they lived inside the service.
final class AdsRulesTests: XCTestCase {
    // MARK: Ids from Info.plist

    func testAnIdIsTakenAsIsAndTrimmed() {
        XCTAssertEqual(AdsRules.id("abc123"), "abc123")
        XCTAssertEqual(AdsRules.id("  p-abc  \n"), "p-abc")
    }

    func testAMissingXcconfigOrPlaceholderIsNoId() {
        XCTAssertEqual(AdsRules.id(nil), "", "key absent")
        XCTAssertEqual(AdsRules.id(""), "")
        XCTAssertEqual(AdsRules.id("   "), "")
        XCTAssertEqual(AdsRules.id("$(JMW_APPODEAL_APP_KEY)"), "", "xcconfig missing: reference unexpanded")
        XCTAssertEqual(AdsRules.id("REPLACE_WITH_APPODEAL_APP_KEY"), "", "the committed example")
        XCTAssertEqual(AdsRules.id(42), "", "not a string")
    }

    func testConfiguredNeedsBothIdsAndAPCodeShape() {
        XCTAssertTrue(AdsRules.configured(appKey: "k", pcode: "p-abc"))
        XCTAssertFalse(AdsRules.configured(appKey: "", pcode: "p-abc"))
        XCTAssertFalse(AdsRules.configured(appKey: "k", pcode: ""))
        XCTAssertFalse(AdsRules.configured(appKey: "k", pcode: "abc"), "an InMobi p-code starts with p-")
    }

    // MARK: Whether ads may run

    func testUnconfiguredNeverRequestsAds() {
        XCTAssertFalse(AdsRules.canRequestAds(
            configured: false, storedGdprApplies: 0, pingGdprApplies: false, tcString: "tc", purposeConsents: "1"
        ))
    }

    func testBeforeTheCmpHasSaidWhichRegimeAppliesThereAreNoAds() {
        XCTAssertFalse(AdsRules.canRequestAds(
            configured: true, storedGdprApplies: nil, pingGdprApplies: nil, tcString: nil, purposeConsents: nil
        ))
    }

    func testOutsideTheTcfAdsMayRun() {
        XCTAssertTrue(AdsRules.canRequestAds(
            configured: true, storedGdprApplies: 0, pingGdprApplies: nil, tcString: nil, purposeConsents: nil
        ), "stored answer")
        XCTAssertTrue(AdsRules.canRequestAds(
            configured: true, storedGdprApplies: nil, pingGdprApplies: false, tcString: nil, purposeConsents: nil
        ), "live answer when nothing is stored")
    }

    func testTheStoredAnswerWinsOverTheLivePing() {
        XCTAssertFalse(AdsRules.canRequestAds(
            configured: true, storedGdprApplies: 1, pingGdprApplies: false, tcString: "", purposeConsents: ""
        ), "stored says GDPR applies and no consent yet; the ping's 'no' does not override")
        XCTAssertTrue(AdsRules.canRequestAds(
            configured: true, storedGdprApplies: 0, pingGdprApplies: true, tcString: "", purposeConsents: ""
        ), "stored says outside the TCF")
    }

    func testUnderTheTcfPurposeOneConsentIsTheFloor() {
        XCTAssertTrue(AdsRules.canRequestAds(
            configured: true, storedGdprApplies: 1, pingGdprApplies: nil, tcString: "CP...", purposeConsents: "1011"
        ))
        XCTAssertFalse(AdsRules.canRequestAds(
            configured: true, storedGdprApplies: 1, pingGdprApplies: nil, tcString: "CP...", purposeConsents: "0111"
        ), "purpose 1 refused")
        XCTAssertFalse(AdsRules.canRequestAds(
            configured: true, storedGdprApplies: 1, pingGdprApplies: nil, tcString: "", purposeConsents: "1"
        ), "no TC string yet")
        XCTAssertFalse(AdsRules.canRequestAds(
            configured: true, storedGdprApplies: 1, pingGdprApplies: nil, tcString: "CP...", purposeConsents: nil
        ), "purposes never written")
    }

    // MARK: Whether Apple's tracking prompt may follow (5.1.1(iv), just-my-weather-i6h8)

    /// Every argument defaults to the case that asks, so each test names
    /// only what it changes.
    private func mayAsk(
        consentAllowsAds: Bool = true,
        cmpLoaded: Bool = true,
        gdprApplies: Bool? = false,
        purposes: String? = nil,
        vendors: String? = nil,
        usRegulationApplies: Bool = false,
        usChoice: AdsRules.UsTrackingChoice? = nil
    ) -> Bool {
        AdsRules.mayAskToTrack(
            consentAllowsAds: consentAllowsAds, cmpLoaded: cmpLoaded, gdprApplies: gdprApplies,
            purposeConsents: purposes, vendorConsents: vendors,
            usRegulationApplies: usRegulationApplies, usChoice: usChoice
        )
    }

    /// The TCF form's AGREE stores every purpose and some vendors.
    private func mayAskUnderTcf(purposes: String?, vendors: String? = "0101") -> Bool {
        mayAsk(gdprApplies: true, purposes: purposes, vendors: vendors)
    }

    private func mayAskUnderUsLaw(_ choice: AdsRules.UsTrackingChoice?) -> Bool {
        mayAsk(usRegulationApplies: true, usChoice: choice)
    }

    func testWhereNoFormAppliesTheTrackingPromptIsTheOneQuestion() {
        XCTAssertTrue(mayAsk())
    }

    func testNoTrackingPromptWhereAdsMayNotRun() {
        XCTAssertFalse(mayAsk(consentAllowsAds: false))
        XCTAssertFalse(mayAsk(consentAllowsAds: false, gdprApplies: true, purposes: "11111111111", vendors: "1"))
        XCTAssertFalse(mayAsk(consentAllowsAds: false, usRegulationApplies: true, usChoice: .accepted))
    }

    /// An offline launch, or one where the CMP errored: the stored keys may
    /// still allow the banner, but nothing says which regime applies now.
    func testNoTrackingPromptOnALaunchWhereTheCmpDidNotLoad() {
        XCTAssertFalse(mayAsk(cmpLoaded: false))
        XCTAssertFalse(mayAsk(cmpLoaded: false, gdprApplies: true, purposes: "11111111111", vendors: "1"))
        XCTAssertFalse(mayAsk(cmpLoaded: false, usRegulationApplies: true, usChoice: .accepted))
        XCTAssertFalse(mayAsk(gdprApplies: nil), "loaded, but it has not said which regime applies")
    }

    func testUnderTheTcfTheTrackingPromptFollowsAgree() {
        XCTAssertTrue(mayAskUnderTcf(purposes: "11111111111"))
        XCTAssertTrue(mayAskUnderTcf(purposes: "1011"), "purposes 1, 3 and 4 are the ones that matter")
        XCTAssertTrue(mayAskUnderTcf(purposes: "11111111111", vendors: nil),
                      "the vendor key not written: a yes on the purposes stands")
    }

    func testUnderTheTcfNoTrackingPromptAfterDisagree() {
        XCTAssertFalse(mayAskUnderTcf(purposes: "00000000000", vendors: "0000"))
        XCTAssertFalse(mayAskUnderTcf(purposes: nil, vendors: nil), "nothing stored")
        XCTAssertFalse(mayAskUnderTcf(purposes: "", vendors: ""))
    }

    /// MORE OPTIONS: ads allowed (purpose 1), personalised ads refused. The
    /// banner runs; the build App Review rejected also asked to track here.
    func testUnderTheTcfNoTrackingPromptWhenPersonalisedAdsWereRefused() {
        XCTAssertFalse(mayAskUnderTcf(purposes: "11000000000"), "3 and 4 refused")
        XCTAssertFalse(mayAskUnderTcf(purposes: "11100000000"), "4 refused")
        XCTAssertFalse(mayAskUnderTcf(purposes: "11010000000"), "3 refused")
        XCTAssertFalse(mayAskUnderTcf(purposes: "0011"), "1 refused")
        XCTAssertFalse(mayAskUnderTcf(purposes: "1"), "shorter than purpose 4")
        XCTAssertFalse(mayAskUnderTcf(purposes: "11111111111", vendors: "0000"), "every vendor refused")
        XCTAssertFalse(mayAskUnderTcf(purposes: "11111111111", vendors: ""), "vendor consents stored, none given")
    }

    /// The TCF form is the answer there: a choice left from a US state
    /// neither opens nor closes the question.
    func testUnderTheTcfAUsChoiceDoesNotDecide() {
        XCTAssertTrue(mayAsk(gdprApplies: true, purposes: "1111", vendors: "1", usChoice: .optedOut))
        XCTAssertFalse(mayAsk(gdprApplies: true, purposes: "0000", vendors: "0", usChoice: .accepted))
    }

    func testUnderUsLawTheTrackingPromptFollowsOnlyAnAcceptedNotice() {
        XCTAssertTrue(mayAskUnderUsLaw(.accepted))
        XCTAssertFalse(mayAskUnderUsLaw(.optedOut), "the rejection: ATT after an opt-out on Do not sell my data")
        XCTAssertFalse(mayAskUnderUsLaw(nil), "swiped away, or not answered yet: not a yes")
    }

    func testAUsNoticeNotAcceptedHoldsWhereNoFormApplies() {
        XCTAssertFalse(mayAsk(usRegulationApplies: false, usChoice: .optedOut), "travelling does not undo a refusal")
        XCTAssertFalse(mayAsk(usRegulationApplies: false, usChoice: .unanswered),
                       "swiped away in a US state, now somewhere with no notice: still not a yes")
        XCTAssertTrue(mayAsk(usRegulationApplies: false, usChoice: .accepted))
        XCTAssertFalse(mayAskUnderUsLaw(.unanswered))
    }

    func testOneOptOutOnTheUsNoticeIsARefusal() {
        func choice(_ sale: Int, _ sharing: Int, _ targeted: Int, _ personalData: Int) -> AdsRules.UsTrackingChoice? {
            AdsRules.usTrackingChoice(
                saleOptOut: sale, sharingOptOut: sharing, targetedAdvertisingOptOut: targeted, personalDataConsents: personalData
            )
        }
        XCTAssertEqual(choice(2, 2, 2, 2), .accepted, "ACCEPT ALL, as the CMP reported it 2026-12-16")
        XCTAssertEqual(choice(0, 2, 0, 0), .accepted, "0: not applicable in this state")
        XCTAssertEqual(choice(2, 2, 2, 0), .accepted)
        XCTAssertEqual(choice(1, 2, 2, 2), .optedOut)
        XCTAssertEqual(choice(2, 1, 2, 2), .optedOut)
        XCTAssertEqual(choice(2, 2, 1, 2), .optedOut)
        XCTAssertEqual(choice(2, 2, 2, 1), .optedOut, "SAVE & CLOSE untouched: the unrelated-purposes switch starts on")
        XCTAssertEqual(choice(1, 1, 1, 1), .optedOut)
        XCTAssertEqual(choice(0, 0, 0, 1), .optedOut)
        XCTAssertNil(choice(0, 0, 0, 0), "says nothing: not an answer, and never a yes")
        XCTAssertNil(choice(0, 0, 0, 2))
    }

    func testAnOptOutIsAlwaysKept() {
        for onFile in [nil, AdsRules.UsTrackingChoice.accepted, .optedOut, .unanswered] {
            for noticeUp in [true, false] {
                XCTAssertEqual(AdsRules.usChoiceToKeep(
                    onFile: onFile, reported: .optedOut, noticeUp: noticeUp, optedOutOnThisNotice: false
                ), .optedOut)
            }
        }
    }

    func testAYesIsKeptOnlyAsAChoiceOnTheNoticeNowUp() {
        XCTAssertEqual(AdsRules.usChoiceToKeep(
            onFile: .optedOut, reported: .accepted, noticeUp: true, optedOutOnThisNotice: false
        ), .accepted, "Privacy choices > ACCEPT ALL after an earlier opt-out")
        XCTAssertEqual(AdsRules.usChoiceToKeep(
            onFile: .optedOut, reported: .accepted, noticeUp: false, optedOutOnThisNotice: false
        ), .optedOut, "a replayed state with no notice up changes nothing")
        XCTAssertNil(AdsRules.usChoiceToKeep(
            onFile: nil, reported: .accepted, noticeUp: false, optedOutOnThisNotice: false
        ))
        XCTAssertEqual(AdsRules.usChoiceToKeep(
            onFile: .optedOut, reported: .accepted, noticeUp: true, optedOutOnThisNotice: true
        ), .optedOut, "a second callback for the same save (the CCPA string knows only sale) cannot undo the opt-out")
    }

    func testAnUnansweredNoticeLeavesAnEarlierAnswerStanding() {
        XCTAssertEqual(AdsRules.usChoiceToKeep(
            onFile: nil, reported: .unanswered, noticeUp: true, optedOutOnThisNotice: false
        ), .unanswered)
        XCTAssertEqual(AdsRules.usChoiceToKeep(
            onFile: .accepted, reported: .unanswered, noticeUp: true, optedOutOnThisNotice: false
        ), .accepted, "Privacy choices opened and swiped away")
        XCTAssertEqual(AdsRules.usChoiceToKeep(
            onFile: .optedOut, reported: .unanswered, noticeUp: true, optedOutOnThisNotice: false
        ), .optedOut)
    }

    func testTheCcpaStringsThirdCharacterIsTheOptOut() {
        XCTAssertEqual(AdsRules.usTrackingChoice(usPrivacyString: "1YYN"), .optedOut)
        XCTAssertEqual(AdsRules.usTrackingChoice(usPrivacyString: "1YNN"), .accepted)
        XCTAssertEqual(AdsRules.usTrackingChoice(usPrivacyString: "1yyn"), .optedOut)
        XCTAssertNil(AdsRules.usTrackingChoice(usPrivacyString: "1---"), "says nothing either way")
        XCTAssertNil(AdsRules.usTrackingChoice(usPrivacyString: ""))
        XCTAssertNil(AdsRules.usTrackingChoice(usPrivacyString: "1Y"))
        XCTAssertEqual(AdsRules.usTrackingChoice(usPrivacyString: "1NNN"), .accepted,
                       "on its own; AdsRules.usChoiceToKeep stops it overwriting an opt-out")
    }

    // MARK: Whether the ad SDK may start (it asks Apple's question itself if it is open)

    func testAdsRunOnceTheTrackingQuestionIsAnswered() {
        XCTAssertTrue(AdsRules.adsMayRun(consentAllowsAds: true, trackingAnswered: true, mayAskToTrack: false),
                      "answered on an earlier launch, whatever the form says now")
        XCTAssertTrue(AdsRules.adsMayRun(consentAllowsAds: true, trackingAnswered: false, mayAskToTrack: true),
                      "about to be asked: the slot is held for the banner")
    }

    func testNoAdsWhileTheTrackingQuestionIsOpenAndMayNotBeAsked() {
        XCTAssertFalse(AdsRules.adsMayRun(consentAllowsAds: true, trackingAnswered: false, mayAskToTrack: false),
                       "an opt-out: starting the SDK would put Apple's prompt up")
    }

    func testNoAdsWithoutTheConsentPlatformsYes() {
        XCTAssertFalse(AdsRules.adsMayRun(consentAllowsAds: false, trackingAnswered: true, mayAskToTrack: false))
        XCTAssertFalse(AdsRules.adsMayRun(consentAllowsAds: false, trackingAnswered: false, mayAskToTrack: true))
    }

    // MARK: Whether a form is still coming after the CMP loads

    func testUnderTheTcfTheFormComesUntilATcStringIsStored() {
        XCTAssertTrue(AdsRules.formExpected(gdprApplies: true, usRegulationApplies: false, tcString: nil, usNoticeShown: false))
        XCTAssertTrue(AdsRules.formExpected(gdprApplies: true, usRegulationApplies: false, tcString: "", usNoticeShown: false))
        XCTAssertFalse(AdsRules.formExpected(gdprApplies: true, usRegulationApplies: false, tcString: "CP...", usNoticeShown: false))
    }

    func testUnderUsStateLawTheNoticeComesOnce() {
        XCTAssertTrue(AdsRules.formExpected(gdprApplies: false, usRegulationApplies: true, tcString: nil, usNoticeShown: false))
        XCTAssertFalse(AdsRules.formExpected(gdprApplies: false, usRegulationApplies: true, tcString: nil, usNoticeShown: true))
    }

    func testElsewhereNoFormIsExpected() {
        XCTAssertFalse(AdsRules.formExpected(gdprApplies: false, usRegulationApplies: false, tcString: nil, usNoticeShown: false))
        XCTAssertFalse(AdsRules.formExpected(gdprApplies: nil, usRegulationApplies: false, tcString: nil, usNoticeShown: false),
                       "the CMP has not said; nothing to wait for beyond the grace")
    }

    // MARK: The Privacy choices row

    func testPrivacyChoicesAreOwedWhereAFormApplies() {
        XCTAssertTrue(AdsRules.privacyOptionsRequired(configured: true, gdprApplies: true, usRegulationApplies: false))
        XCTAssertTrue(AdsRules.privacyOptionsRequired(configured: true, gdprApplies: false, usRegulationApplies: true))
        XCTAssertFalse(AdsRules.privacyOptionsRequired(configured: true, gdprApplies: false, usRegulationApplies: false))
        XCTAssertFalse(AdsRules.privacyOptionsRequired(configured: true, gdprApplies: nil, usRegulationApplies: false))
        XCTAssertFalse(AdsRules.privacyOptionsRequired(configured: false, gdprApplies: true, usRegulationApplies: true),
                       "no CMP without ids, so no row")
    }
}
