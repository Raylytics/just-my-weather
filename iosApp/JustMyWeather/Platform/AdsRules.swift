import Foundation

/// The decisions AdsService makes from plain values: which ids count, whether
/// the consent platform's stored answer allows ads, whether its form is still
/// to come, and whether a "Privacy choices" entry is owed. Nothing here
/// touches the InMobi CMP or Appodeal, so AdsRulesTests runs them without
/// either SDK; AdsService reads the SDK and UserDefaults and hands the
/// values in.
enum AdsRules {
    /// An id from Info.plist (filled in from Config/Ads.xcconfig), or empty:
    /// a missing xcconfig leaves the `$(...)` reference unexpanded, and the
    /// committed example carries placeholders; neither is an id.
    static func id(_ value: Any?) -> String {
        let s = (value as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty || s.hasPrefix("$(") || s.hasPrefix("REPLACE_WITH") { return "" }
        return s
    }

    /// Both ids present, and the p-code shaped like one (the release gate,
    /// scripts/ios/common.sh require_ads_configured, checks the same).
    static func configured(appKey: String, pcode: String) -> Bool {
        !appKey.isEmpty && pcode.hasPrefix("p-")
    }

    /// What the CMP last said, persisted by it across launches in the IAB
    /// keys (so a stored choice holds offline, or while the CMP is failing
    /// to load this time): under the TCF (GDPR applies) a TC string with
    /// purpose 1 (store and/or access information on a device) consented is
    /// the floor every ad request needs; outside the TCF ads may run, with
    /// the US opt-out riding on the GPP string the networks read; before the
    /// CMP has said which applies, no ads.
    ///
    /// - storedGdprApplies: `IABTCF_gdprApplies` (1 or 0), or nil when the
    ///   CMP has not written it; pingGdprApplies is then the SDK's live
    ///   answer, itself nil before the CMP has loaded.
    static func canRequestAds(
        configured: Bool,
        storedGdprApplies: Int?,
        pingGdprApplies: Bool?,
        tcString: String?,
        purposeConsents: String?
    ) -> Bool {
        guard configured else { return false }
        guard let gdprApplies = storedGdprApplies.map({ $0 == 1 }) ?? pingGdprApplies else { return false }
        if !gdprApplies { return true }
        return !(tcString ?? "").isEmpty && (purposeConsents ?? "").hasPrefix("1")
    }

    /// What the user answered on the US opt-out notice. AdsService keeps it
    /// under `usTrackingChoiceKey`, because the CMP stores only the encoded
    /// GPP string, whose layout differs per state section.
    enum UsTrackingChoice: String {
        /// Closed the notice with nothing opted out of (ACCEPT ALL, or SAVE
        /// & CLOSE with every opt-out switch off).
        case accepted
        /// Left at least one opt-out on: a request not to track.
        case optedOut
        /// Saw the notice and closed it without answering. Not a yes, and
        /// kept on file so it stays "not a yes" on a later launch from
        /// somewhere no notice applies.
        case unanswered
    }

    static let usTrackingChoiceKey = "JMW_UsTrackingChoice"

    /// The notice's answer from the fields the CMP reports with a choice.
    /// The three opt-outs read 1 opted out, 2 did not opt out, 0 not
    /// applicable in the user's state; the fourth switch on the notice
    /// (personal data used for unrelated purposes) is a consent, where 1 is
    /// no consent and 2 consent. One refusal among them is enough: App
    /// Review reads any opt-out left on as "asked not to be tracked". A yes
    /// needs an explicit "did not opt out": values that say nothing (all
    /// zero, a default or empty report) are no answer at all, nil.
    static func usTrackingChoice(
        saleOptOut: Int,
        sharingOptOut: Int,
        targetedAdvertisingOptOut: Int,
        personalDataConsents: Int
    ) -> UsTrackingChoice? {
        let optOuts = [saleOptOut, sharingOptOut, targetedAdvertisingOptOut]
        if optOuts.contains(1) || personalDataConsents == 1 { return .optedOut }
        return optOuts.contains(2) ? .accepted : nil
    }

    /// The same answer from the older CCPA privacy string ("1YNN": version,
    /// notice given, opted out of sale, LSPA), for a notice configured that
    /// way. Nil when the string says nothing either way ("1---").
    static func usTrackingChoice(usPrivacyString: String) -> UsTrackingChoice? {
        let chars = Array(usPrivacyString.uppercased())
        guard chars.count >= 3 else { return nil }
        switch chars[2] {
        case "Y": return .optedOut
        case "N": return .accepted
        default: return nil
        }
    }

    /// What stays on file when the notice reports `reported`. Every doubt
    /// falls towards "not a yes":
    /// - an opt-out is always kept, whenever it arrives;
    /// - a yes is kept only while the notice is up (otherwise it is a stored
    ///   or default state being replayed, not a choice), and never over an
    ///   opt-out made on that same showing of the notice (the CMP has two
    ///   callbacks, and the older CCPA one knows only about "sale");
    /// - a notice closed unanswered leaves an earlier answer standing.
    static func usChoiceToKeep(
        onFile: UsTrackingChoice?,
        reported: UsTrackingChoice,
        noticeUp: Bool,
        optedOutOnThisNotice: Bool
    ) -> UsTrackingChoice? {
        switch reported {
        case .optedOut: return .optedOut
        case .accepted: return noticeUp && !optedOutOnThisNotice ? .accepted : onFile
        case .unanswered: return onFile ?? .unanswered
        }
    }

    /// Whether Apple's tracking prompt (ATT) may follow the consent
    /// platform's answer. Deliberately stricter than `canRequestAds`: the
    /// law lets ads run on an opted-out or unanswered US notice, but ATT
    /// may only be shown to someone who has said yes on the form before it,
    /// never to someone who has just refused there. App Review rejected
    /// 0.5.0 (7) under 5.1.1(iv) for exactly that: the gate was
    /// `canRequestAds`, so an opt-out on the US notice was followed by ATT
    /// (just-my-weather-i6h8).
    ///
    /// - Before the CMP has said which regime applies on THIS launch
    ///   (`cmpLoaded` false, or `gdprApplies` nil): no. A launch where the
    ///   CMP failed to load cannot tell a US state from anywhere else.
    /// - Under the TCF: consent to purpose 1 (store/access information on a
    ///   device) and to the two personalised-advertising purposes, 3 (create
    ///   profiles) and 4 (use profiles), with not every vendor refused.
    ///   The form's AGREE gives all of it; DISAGREE, or a MORE OPTIONS
    ///   choice that leaves personalised ads off, does not.
    /// - Outside the TCF, a US notice opted out of or closed unanswered is
    ///   a no wherever the user is now. (Under the TCF its form decides.)
    /// - Under a US state law: only after the notice was answered with no
    ///   opt-out. A notice swiped away, or never shown, is not a yes.
    /// - Where no form applies, ATT is the one question, and is asked.
    ///
    /// `gdprApplies` is true if either the stored key or the live CMP says
    /// so (AdsService): a stale "no" from another country must not open
    /// the question.
    static func mayAskToTrack(
        consentAllowsAds: Bool,
        cmpLoaded: Bool,
        gdprApplies: Bool?,
        purposeConsents: String?,
        vendorConsents: String?,
        usRegulationApplies: Bool,
        usChoice: UsTrackingChoice?
    ) -> Bool {
        guard consentAllowsAds, cmpLoaded, let gdprApplies else { return false }
        if gdprApplies {
            let purposes = Array(purposeConsents ?? "")
            let personalisedAds = [1, 3, 4].allSatisfy { $0 <= purposes.count && purposes[$0 - 1] == "1" }
            // Absent vendor consents are not held against a yes on the
            // purposes (the CMP may not have written the key); present and
            // all refused, no vendor may track, so there is nothing to ask.
            return personalisedAds && (vendorConsents?.contains("1") ?? true)
        }
        if let usChoice, usChoice != .accepted { return false }
        if usRegulationApplies { return usChoice == .accepted }
        return true
    }

    /// Whether the ad SDK may start and a banner show: the consent platform
    /// allows ads (`canRequestAds`), and Apple's tracking question is either
    /// answered or about to be asked. With it open and not askable the SDK
    /// must stay down, because Appodeal's bundled consent manager asks the
    /// question itself when it initializes (AdsService's comment); so
    /// someone who said no on the form gets no banner rather than a prompt.
    static func adsMayRun(consentAllowsAds: Bool, trackingAnswered: Bool, mayAskToTrack: Bool) -> Bool {
        consentAllowsAds && (trackingAnswered || mayAskToTrack)
    }

    /// Once the CMP has loaded, whether a form is still coming: under the
    /// TCF, no TC string yet means the form; under US state law, a notice
    /// not yet shown means the notice; elsewhere, or with a choice on file,
    /// nothing.
    static func formExpected(
        gdprApplies: Bool?,
        usRegulationApplies: Bool,
        tcString: String?,
        usNoticeShown: Bool
    ) -> Bool {
        if gdprApplies == true { return (tcString ?? "").isEmpty }
        if usRegulationApplies { return !usNoticeShown }
        return false
    }

    /// A "Privacy choices" entry is owed wherever a form applies: the TCF
    /// regions and the US states with an opt-out notice.
    static func privacyOptionsRequired(configured: Bool, gdprApplies: Bool?, usRegulationApplies: Bool) -> Bool {
        configured && (gdprApplies == true || usRegulationApplies)
    }
}
