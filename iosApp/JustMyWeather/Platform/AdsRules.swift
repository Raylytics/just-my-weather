import Foundation

/// The decisions AdsService makes from plain values: which ids count,
/// whether Apple's tracking prompt may follow Google's consent answer, and
/// whether a US opt-out is on file. Nothing here touches Google's SDKs, so
/// AdsRulesTests runs them without either; AdsService reads the SDKs and
/// UserDefaults and hands the values in.
enum AdsRules {
    /// An id from Info.plist (filled in from the xcconfigs), or empty: a
    /// build setting that was never defined leaves the `$(...)` reference
    /// unexpanded, and the committed example carries placeholders; neither
    /// is an id.
    static func id(_ value: Any?) -> String {
        let s = (value as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty || s.hasPrefix("$(") || s.contains("XXXX") || s.contains("NNNN") { return "" }
        return s
    }

    /// Both ids present and shaped like AdMob's: an app id
    /// (`ca-app-pub-…~…`) and a banner unit (`ca-app-pub-…/…`). The release
    /// gate (scripts/ios/common.sh, require_ads_configured) checks the same.
    static func configured(appID: String, bannerUnitID: String) -> Bool {
        appID.hasPrefix("ca-app-pub-") && appID.contains("~")
            && bannerUnitID.hasPrefix("ca-app-pub-") && bannerUnitID.contains("/")
    }

    /// Which consent regime Google says applies here, and how far along it
    /// is (AdsService.consentState reads it from UMP).
    enum ConsentState {
        /// UMP has not said (no request has returned yet).
        case unknown
        /// A consent form applies and has not been answered.
        case formDue
        /// A consent form applies and was answered, one way or the other
        /// (EEA, UK, Switzerland: the IAB TCF keys hold the answer).
        case formAnswered
        /// No consent form applies: a US state with an opt-out, or a place
        /// with no rule. Nothing is shown at launch there.
        case noForm
    }

    /// The regime from what UMP reports: its consent status (0 unknown,
    /// 1 required, 2 not required, 3 obtained) and `IABTCF_gdprApplies`
    /// (1 where the EEA consent form applies; 0 or absent elsewhere).
    /// The status alone cannot tell the regimes apart: an IDFA explainer
    /// message published in AdMob also reads "required", then "obtained",
    /// outside the EEA. A TCF key that says the form applies wins over a
    /// status that says nothing is required, so a doubt lands on the
    /// stricter rule.
    static func consentState(status: Int, gdprApplies: Int?) -> ConsentState {
        switch status {
        case 1: return .formDue
        case 2, 3: return gdprApplies == 1 ? .formAnswered : .noForm
        default: return .unknown
        }
    }

    /// Whether Apple's tracking prompt (ATT) may follow Google's answer.
    /// Deliberately stricter than Google's `canRequestAds`, which also
    /// holds for someone who refused: the law lets ads run for them, but
    /// ATT may only be shown to someone who has said yes on the form before
    /// it, or who was asked nothing before it. App Review rejected
    /// 0.5.0 (7) under 5.1.1(iv) for a prompt that followed an opt-out, and
    /// 0.4.2 (4) for one that came before the consent form.
    ///
    /// - Before Google has answered on THIS launch: no. A stored answer
    ///   cannot tell whether a form is about to show.
    /// - A form due and not answered: no.
    /// - A form answered: only with consent to purpose 1 (store/access
    ///   information on a device) and to the two personalised-advertising
    ///   purposes, 3 (create profiles) and 4 (use profiles), and not every
    ///   vendor refused. The form's Consent gives all of it; Do not
    ///   consent, or Manage options with personalised ads left off, does
    ///   not.
    /// - No form: ATT is the one question, and is asked, unless a US
    ///   opt-out is on file (`usOptedOut`), or a form was answered with a
    ///   no somewhere else. Someone who refused on the EEA form and then
    ///   opens the app where no form applies (they travelled, or Google
    ///   now places them elsewhere) still has that refusal stored: UMP
    ///   reports "nothing required" and leaves the TCF answer in place
    ///   (seen 2026-12-18, EEA then US on one install). A stored answer
    ///   that is not a yes closes the question whatever the region says
    ///   now. Nothing stored, the case of everyone who never saw a form,
    ///   leaves it open.
    static func mayAskToTrack(
        consentAllowsAds: Bool,
        answeredThisLaunch: Bool,
        consent: ConsentState,
        purposeConsents: String?,
        vendorConsents: String?,
        usOptedOut: Bool
    ) -> Bool {
        guard consentAllowsAds, answeredThisLaunch else { return false }
        switch consent {
        case .unknown, .formDue:
            return false
        case .formAnswered:
            return saidYes(purposeConsents: purposeConsents, vendorConsents: vendorConsents)
        case .noForm:
            // An empty string is no answer, as an absent key is. Read as a
            // refusal it would close the question for everyone in a
            // no-form region if UMP ever wrote one there, and App Review
            // rejected 0.5.0 (6) for a build in which it could not find
            // the tracking prompt.
            let answeredAForm = !(purposeConsents ?? "").isEmpty
            if answeredAForm, !saidYes(purposeConsents: purposeConsents, vendorConsents: vendorConsents) {
                return false
            }
            return !usOptedOut
        }
    }

    /// A yes on the consent form, read from the TCF keys it stores:
    /// purposes 1, 3 and 4 consented, and not every vendor refused.
    private static func saidYes(purposeConsents: String?, vendorConsents: String?) -> Bool {
        let purposes = Array(purposeConsents ?? "")
        let personalisedAds = [1, 3, 4].allSatisfy { $0 <= purposes.count && purposes[$0 - 1] == "1" }
        // Absent vendor consents are not held against a yes on the
        // purposes (the key may not have been written); present and all
        // refused, no vendor may track, so there is nothing to ask.
        return personalisedAds && (vendorConsents?.contains("1") ?? true)
    }

    /// The IAB GPP section ids of the US privacy sections: 7 is the
    /// national one, 8 and up one per state.
    private static let usSections = 7 ... 99

    /// Whether the GPP string on file carries a US opt-out: of sale, of
    /// sharing, or of targeted advertising. UMP writes the string when the
    /// user answers the opt-out form reached from Privacy choices.
    ///
    /// Only the national section (id 7) is read. Any other US section, or
    /// a string that does not parse, counts as an opt-out: every doubt
    /// falls towards "do not ask". (Not yet seen from Google: on
    /// 2026-12-17 the AdMob account had no US states message published,
    /// so UMP wrote no GPP string. The layout is the IAB's.)
    ///
    /// - gppString: `IABGPP_HDR_GppString`, the header and each section
    ///   joined by `~`.
    /// - sectionIds: `IABGPP_GppSID`, the ids of those sections joined by
    ///   `_`.
    static func usOptedOut(gppString: String?, sectionIds: String?) -> Bool {
        let ids = (sectionIds ?? "").split(whereSeparator: { !$0.isNumber }).compactMap { Int($0) }
        let us = ids.filter { usSections.contains($0) }
        guard !us.isEmpty else { return false }
        let parts = (gppString ?? "").split(separator: "~", omittingEmptySubsequences: false).map(String.init)
        // The header, then one part per section, in the order of the ids.
        guard us == [7], parts.count == ids.count + 1, let at = ids.firstIndex(of: 7) else { return true }
        // A section is its core segment, then optional ones after a dot.
        let core = parts[at + 1].split(separator: ".").first.map(String.init) ?? ""
        guard let bits = bits(base64url: core), bits.count >= 24 else { return true }
        // Six bits of version, six two-bit notice fields, then the three
        // opt-outs: 1 opted out, 2 did not, 0 not applicable.
        func field(_ offset: Int) -> Int { (bits[offset] ? 2 : 0) + (bits[offset + 1] ? 1 : 0) }
        return [18, 20, 22].contains { field($0) == 1 }
    }

    /// The bits of a base64url string, most significant first, or nil when
    /// a character is outside that alphabet.
    private static func bits(base64url: String) -> [Bool]? {
        let alphabet = Array("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_")
        var out: [Bool] = []
        for char in base64url {
            guard let value = alphabet.firstIndex(of: char) else { return nil }
            for shift in stride(from: 5, through: 0, by: -1) { out.append((value >> shift) & 1 == 1) }
        }
        return out
    }
}
