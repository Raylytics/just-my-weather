import XCTest
@testable import JustMyWeather

/// AdsService's decisions, with the SDK and UserDefaults values handed in as
/// plain data: no Google SDK, no network. The paths these cover are the
/// tables in docs/APP_REVIEW.md.
final class AdsRulesTests: XCTestCase {
    // MARK: Ids from Info.plist

    func testAnIdIsTakenAsIsAndTrimmed() {
        XCTAssertEqual(AdsRules.id("ca-app-pub-1~2"), "ca-app-pub-1~2")
        XCTAssertEqual(AdsRules.id("  ca-app-pub-1/2  \n"), "ca-app-pub-1/2")
    }

    func testAnUndefinedSettingOrPlaceholderIsNoId() {
        XCTAssertEqual(AdsRules.id(nil), "", "key absent")
        XCTAssertEqual(AdsRules.id(""), "")
        XCTAssertEqual(AdsRules.id("   "), "")
        XCTAssertEqual(AdsRules.id("$(ADMOB_APP_ID)"), "", "build setting undefined: reference unexpanded")
        XCTAssertEqual(AdsRules.id("ca-app-pub-XXXXXXXXXXXXXXXX~NNNNNNNNNN"), "", "the committed example")
        XCTAssertEqual(AdsRules.id(42), "", "not a string")
    }

    func testConfiguredNeedsAnAppIdAndABannerUnit() {
        XCTAssertTrue(AdsRules.configured(appID: "ca-app-pub-1~2", bannerUnitID: "ca-app-pub-1/3"))
        XCTAssertFalse(AdsRules.configured(appID: "", bannerUnitID: "ca-app-pub-1/3"))
        XCTAssertFalse(AdsRules.configured(appID: "ca-app-pub-1~2", bannerUnitID: ""))
        XCTAssertFalse(AdsRules.configured(appID: "ca-app-pub-1/3", bannerUnitID: "ca-app-pub-1/3"), "a unit is not an app id")
        XCTAssertFalse(AdsRules.configured(appID: "ca-app-pub-1~2", bannerUnitID: "ca-app-pub-1~2"), "an app id is not a unit")
        XCTAssertFalse(AdsRules.configured(appID: "app~2", bannerUnitID: "unit/3"))
    }

    // MARK: Which consent regime applies

    func testBeforeUmpHasAnsweredTheRegimeIsUnknown() {
        XCTAssertEqual(AdsRules.consentState(status: 0, gdprApplies: nil), .unknown)
        XCTAssertEqual(AdsRules.consentState(status: 0, gdprApplies: 1), .unknown)
        XCTAssertEqual(AdsRules.consentState(status: 9, gdprApplies: 0), .unknown, "a status this code does not know")
    }

    func testAStatusOfRequiredIsAFormStillDueWhereverItIs() {
        XCTAssertEqual(AdsRules.consentState(status: 1, gdprApplies: 1), .formDue, "the EEA form")
        XCTAssertEqual(AdsRules.consentState(status: 1, gdprApplies: 0), .formDue, "an IDFA explainer message")
        XCTAssertEqual(AdsRules.consentState(status: 1, gdprApplies: nil), .formDue)
    }

    func testObtainedIsAnAnsweredFormOnlyWhereTheTcfApplies() {
        XCTAssertEqual(AdsRules.consentState(status: 3, gdprApplies: 1), .formAnswered)
        // Seen 2026-12-17 on a US network: the IDFA explainer leaves the
        // status at "obtained" with gdprApplies 0. No consent form was shown.
        XCTAssertEqual(AdsRules.consentState(status: 3, gdprApplies: 0), .noForm)
        XCTAssertEqual(AdsRules.consentState(status: 3, gdprApplies: nil), .noForm)
    }

    func testNotRequiredIsNoFormUnlessTheTcfKeySaysOtherwise() {
        XCTAssertEqual(AdsRules.consentState(status: 2, gdprApplies: 0), .noForm)
        XCTAssertEqual(AdsRules.consentState(status: 2, gdprApplies: nil), .noForm)
        XCTAssertEqual(AdsRules.consentState(status: 2, gdprApplies: 1), .formAnswered, "the stricter rule on a doubt")
    }

    // MARK: Whether Apple's tracking prompt may follow

    private let allPurposes = "11111111111"
    private let noPurposes = "00000000000"

    private func mayAsk(
        consentAllowsAds: Bool = true,
        answeredThisLaunch: Bool = true,
        consent: AdsRules.ConsentState,
        purposeConsents: String? = nil,
        vendorConsents: String? = nil,
        usOptedOut: Bool = false
    ) -> Bool {
        AdsRules.mayAskToTrack(
            consentAllowsAds: consentAllowsAds,
            answeredThisLaunch: answeredThisLaunch,
            consent: consent,
            purposeConsents: purposeConsents,
            vendorConsents: vendorConsents,
            usOptedOut: usOptedOut
        )
    }

    /// 0.4.2 (4) was rejected for a tracking prompt that came before the
    /// consent form: a stored answer does not say a form is not coming.
    func testNothingIsAskedBeforeGoogleHasAnsweredOnThisLaunch() {
        XCTAssertFalse(mayAsk(answeredThisLaunch: false, consent: .noForm))
        XCTAssertFalse(mayAsk(answeredThisLaunch: false, consent: .formAnswered, purposeConsents: allPurposes))
    }

    func testNothingIsAskedWhereAdsMayNotRun() {
        XCTAssertFalse(mayAsk(consentAllowsAds: false, consent: .noForm))
        XCTAssertFalse(mayAsk(consentAllowsAds: false, consent: .formAnswered, purposeConsents: allPurposes))
    }

    func testNothingIsAskedWhileAFormIsDueOrTheRegimeUnknown() {
        XCTAssertFalse(mayAsk(consent: .formDue, purposeConsents: allPurposes))
        XCTAssertFalse(mayAsk(consent: .unknown, purposeConsents: allPurposes))
    }

    func testConsentOnTheFormOpensTheQuestion() {
        XCTAssertTrue(mayAsk(consent: .formAnswered, purposeConsents: allPurposes, vendorConsents: "0010"))
        XCTAssertTrue(mayAsk(consent: .formAnswered, purposeConsents: allPurposes), "vendor consents not written")
    }

    /// 0.5.0 (7) was rejected for a tracking prompt that followed a no.
    func testARefusalOnTheFormIsNeverFollowedByThePrompt() {
        XCTAssertFalse(mayAsk(consent: .formAnswered, purposeConsents: noPurposes), "Manage options, Confirm choices")
        XCTAssertFalse(mayAsk(consent: .formAnswered, purposeConsents: nil), "nothing stored")
        XCTAssertFalse(mayAsk(consent: .formAnswered, purposeConsents: ""))
    }

    func testAPartialChoiceWithoutPersonalisedAdsIsNotAYes() {
        XCTAssertFalse(mayAsk(consent: .formAnswered, purposeConsents: "01111111111"), "purpose 1 off")
        XCTAssertFalse(mayAsk(consent: .formAnswered, purposeConsents: "11011111111"), "purpose 3 off")
        XCTAssertFalse(mayAsk(consent: .formAnswered, purposeConsents: "11101111111"), "purpose 4 off")
        XCTAssertTrue(mayAsk(consent: .formAnswered, purposeConsents: "10110000000"), "1, 3 and 4 are the ones that count")
        XCTAssertFalse(mayAsk(consent: .formAnswered, purposeConsents: "101"), "too short to hold purpose 4")
    }

    func testEveryVendorRefusedIsNotAYes() {
        XCTAssertFalse(mayAsk(consent: .formAnswered, purposeConsents: allPurposes, vendorConsents: "0000"))
    }

    func testWhereNoFormAppliesThePromptIsTheOneQuestion() {
        XCTAssertTrue(mayAsk(consent: .noForm))
    }

    func testAUsOptOutOnFileClosesTheQuestion() {
        XCTAssertFalse(mayAsk(consent: .noForm, usOptedOut: true))
    }

    /// Refused on the EEA form, then opened where no form applies: UMP says
    /// nothing is required and leaves the refusal stored (seen 2026-12-18).
    /// The prompt after that would be one that follows a no (5.1.1(iv)).
    func testARefusalStoredElsewhereClosesTheQuestionWhereNoFormApplies() {
        XCTAssertFalse(mayAsk(consent: .noForm, purposeConsents: noPurposes), "Do not consent")
        XCTAssertFalse(mayAsk(consent: .noForm, purposeConsents: "10000000000"), "a partial choice: purpose 1 only")
        XCTAssertFalse(mayAsk(consent: .noForm, purposeConsents: allPurposes, vendorConsents: "0000"), "every vendor refused")
    }

    func testAYesStoredElsewhereLeavesTheQuestionOpenWhereNoFormApplies() {
        XCTAssertTrue(mayAsk(consent: .noForm, purposeConsents: allPurposes, vendorConsents: "0101"))
        XCTAssertTrue(mayAsk(consent: .noForm, purposeConsents: allPurposes), "vendor consents not written")
        XCTAssertFalse(mayAsk(consent: .noForm, purposeConsents: allPurposes, usOptedOut: true), "a US opt-out still closes it")
    }

    /// Everyone who never saw a form: asked, as before. An empty string is
    /// no answer either (App Review rejected 0.5.0 (6) for a build in which
    /// it could not find the prompt).
    func testNothingStoredLeavesTheQuestionOpenWhereNoFormApplies() {
        XCTAssertTrue(mayAsk(consent: .noForm, purposeConsents: nil))
        XCTAssertTrue(mayAsk(consent: .noForm, purposeConsents: ""))
    }

    func testUnderTheTcfItsFormDecidesNotAnOldUsOptOut() {
        XCTAssertTrue(mayAsk(consent: .formAnswered, purposeConsents: allPurposes, usOptedOut: true))
    }

    // MARK: A US opt-out in the GPP string

    /// The national section's core segment: version 1, six notice fields,
    /// then the three opt-outs, then the rest of the section as zeros.
    private func usNational(sale: Int, sharing: Int, targeted: Int) -> String {
        var bits = [false, false, false, false, false, true]
        for value in [1, 1, 1, 1, 1, 1, sale, sharing, targeted] {
            bits.append(value & 2 != 0)
            bits.append(value & 1 != 0)
        }
        bits += Array(repeating: false, count: 60 - bits.count)
        let alphabet = Array("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_")
        return stride(from: 0, to: bits.count, by: 6).map { start in
            String(alphabet[bits[start ..< start + 6].reduce(0) { $0 * 2 + ($1 ? 1 : 0) }])
        }.joined()
    }

    /// The header is not read; any text stands in for it.
    private let header = "DBABLA"

    func testNoGppStringIsNoOptOut() {
        XCTAssertFalse(AdsRules.usOptedOut(gppString: nil, sectionIds: nil))
        XCTAssertFalse(AdsRules.usOptedOut(gppString: "", sectionIds: ""))
        XCTAssertFalse(AdsRules.usOptedOut(gppString: "\(header)~CPXxRfAPXxRfA", sectionIds: "2"), "the TCF section alone")
    }

    func testANationalSectionWithNothingOptedOutIsNoOptOut() {
        let section = usNational(sale: 2, sharing: 2, targeted: 2)
        XCTAssertFalse(AdsRules.usOptedOut(gppString: "\(header)~\(section)", sectionIds: "7"))
        XCTAssertFalse(AdsRules.usOptedOut(gppString: "\(header)~\(section).QA", sectionIds: "7"), "with a GPC segment")
        let notApplicable = usNational(sale: 0, sharing: 0, targeted: 0)
        XCTAssertFalse(AdsRules.usOptedOut(gppString: "\(header)~\(notApplicable)", sectionIds: "7"))
    }

    func testAnyOneOptOutCounts() {
        for (sale, sharing, targeted) in [(1, 2, 2), (2, 1, 2), (2, 2, 1), (1, 1, 1)] {
            let section = usNational(sale: sale, sharing: sharing, targeted: targeted)
            XCTAssertTrue(
                AdsRules.usOptedOut(gppString: "\(header)~\(section)", sectionIds: "7"),
                "sale \(sale) sharing \(sharing) targeted \(targeted)"
            )
        }
    }

    func testTheNationalSectionIsFoundAmongOthers() {
        let optedOut = usNational(sale: 1, sharing: 2, targeted: 2)
        let clear = usNational(sale: 2, sharing: 2, targeted: 2)
        XCTAssertTrue(AdsRules.usOptedOut(gppString: "\(header)~CPXxRfAPXxRfA~\(optedOut)", sectionIds: "2_7"))
        XCTAssertFalse(AdsRules.usOptedOut(gppString: "\(header)~CPXxRfAPXxRfA~\(clear)", sectionIds: "2_7"))
        XCTAssertTrue(AdsRules.usOptedOut(gppString: "\(header)~CPXxRfAPXxRfA~\(optedOut)", sectionIds: "2,7"), "another separator")
    }

    /// Every doubt falls towards "do not ask".
    func testAUsSectionThatCannotBeReadCountsAsAnOptOut() {
        let clear = usNational(sale: 2, sharing: 2, targeted: 2)
        XCTAssertTrue(AdsRules.usOptedOut(gppString: "\(header)~\(clear)", sectionIds: "8"), "a state section")
        XCTAssertTrue(AdsRules.usOptedOut(gppString: "\(header)~\(clear)~\(clear)", sectionIds: "7_8"), "two US sections")
        XCTAssertTrue(AdsRules.usOptedOut(gppString: header, sectionIds: "7"), "the section is missing")
        XCTAssertTrue(AdsRules.usOptedOut(gppString: nil, sectionIds: "7"), "ids without a string")
        XCTAssertTrue(AdsRules.usOptedOut(gppString: "\(header)~BV", sectionIds: "7"), "too short")
        XCTAssertTrue(AdsRules.usOptedOut(gppString: "\(header)~BV!!AAAA", sectionIds: "7"), "not base64url")
    }
}
