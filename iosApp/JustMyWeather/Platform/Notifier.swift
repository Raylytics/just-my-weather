import Shared
import UserNotifications

/// iOS twin of Android's AlertNotifier, with the same words: a rule's title is
/// "<subject> alert" and its body the decision's reason; a safety alert is the
/// NWS event over its headline. Quiet hours post `.passive` (no sound, no
/// banner); safety alerts post `.timeSensitive` and ignore quiet hours.
///
/// A rule's sound (the shared `AlertSound`) is set on each notification, as
/// iOS has no channels: the phone's sound, none, or a bundled file by name
/// (iosApp/project.yml bundles Android's res/raw copy). Quiet hours outrank it.
///
/// A rule's notification carries the two snooze buttons (the shared
/// `SnoozeChoice`) unless this firing is its last; the app delegate hands a
/// tap on one to `IosApp.snoozeAlert`.
final class Notifier: NSObject, AlertNotifications {
    /// The category whose actions are the snooze buttons.
    static let ruleCategory = "personal-alert"
    /// Where a rule notification carries its rule's id.
    static let ruleIdKey = "ruleId"
    private static let snoozePrefix = "snooze."

    /// Registered at launch, before any notification can need them. Listed
    /// by hand: Swift has no view of a Kotlin enum's entries.
    static func registerCategories() {
        let actions = [SnoozeChoice.hour, SnoozeChoice.morning].map { choice in
            // No options: the snooze is saved in the background, without
            // opening the app, as Android's buttons do.
            UNNotificationAction(identifier: snoozePrefix + choice.key, title: choice.label, options: [])
        }
        let category = UNNotificationCategory(
            identifier: ruleCategory, actions: actions, intentIdentifiers: [], options: []
        )
        UNUserNotificationCenter.current().setNotificationCategories([category])
    }

    /// The `SnoozeChoice` key of a snooze button, or nil for any other
    /// response (a tap on the notification, a dismissal).
    static func snoozeChoiceKey(for actionIdentifier: String) -> String? {
        guard actionIdentifier.hasPrefix(snoozePrefix) else { return nil }
        return String(actionIdentifier.dropFirst(snoozePrefix.count))
    }

    func notify(rule: AlertRule, decision: FireDecision, silent: Bool) {
        let content = UNMutableNotificationContent()
        content.title = "\(rule.subject.label) alert"
        content.body = decision.reason
        if silent {
            if #available(iOS 15.0, *) { content.interruptionLevel = .passive }
        } else {
            content.sound = Self.sound(for: rule.sound)
        }
        if rule.offersSnooze {
            content.categoryIdentifier = Self.ruleCategory
            content.userInfo = [Self.ruleIdKey: rule.id]
        }
        // Stable id per rule, so a re-fire replaces rather than stacks.
        post(id: "rule-\(rule.id)", content)
    }

    /// What a rule's notification plays outside quiet hours. Nil is
    /// silence: the banner still shows, which only quiet hours take away.
    static func sound(for sound: AlertSound) -> UNNotificationSound? {
        if sound == AlertSound.silent { return nil }
        if let file = sound.file { return UNNotificationSound(named: UNNotificationSoundName(file)) }
        return .default
    }

    func notifySafety(alert: ActiveAlert) {
        let content = UNMutableNotificationContent()
        content.title = alert.event
        // NWS sometimes sends no headline; the event always stands in.
        content.body = alert.headline.isEmpty ? alert.event : alert.headline
        content.sound = .default
        if #available(iOS 15.0, *) { content.interruptionLevel = .timeSensitive }
        post(id: "safety-\(alert.id)", content)
    }

    private func post(id: String, _ content: UNNotificationContent) {
        let request = UNNotificationRequest(identifier: id, content: content, trigger: nil)
        UNUserNotificationCenter.current().add(request)
    }
}
