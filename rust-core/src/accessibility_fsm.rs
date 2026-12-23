/// Deterministic Multi-OEM & Multi-Locale Accessibility Finite State Machine for Frostify.
///
/// Protocol per serialized node line (tab-separated `\t`):
/// `index \t view_id \t class_name \t text \t content_desc \t clickable(0|1) \t enabled(0|1) \t scrollable(0|1)`

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct UiNode<'a> {
    pub index: i32,
    pub view_id: &'a str,
    pub class_name: &'a str,
    pub text: &'a str,
    pub content_desc: &'a str,
    pub is_clickable: bool,
    pub is_enabled: bool,
    pub is_scrollable: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum FsmStage {
    FindForceStop = 0,
    ConfirmDialog = 1,
}

impl FsmStage {
    pub fn from_i32(code: i32) -> Self {
        match code {
            1 => FsmStage::ConfirmDialog,
            _ => FsmStage::FindForceStop,
        }
    }
}

/// Action codes returned across JNI as `[action_code, node_index]`:
/// `0` = Wait for next accessibility event
/// `1` = Click `node_index`
/// `2` = App is already force-stopped (button found disabled) -> navigate back immediately
/// `3` = Scroll `node_index` forward to reveal Force Stop button
/// `4` = Safety abort (unexpected dangerous dialog detected)
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum FsmDecision {
    Wait,
    ClickNode(i32),
    AlreadyStopped,
    ScrollForward(i32),
    SafetyAbort,
}

impl FsmDecision {
    pub fn to_jni_pair(self) -> [i32; 2] {
        match self {
            FsmDecision::Wait => [0, -1],
            FsmDecision::ClickNode(idx) => [1, idx],
            FsmDecision::AlreadyStopped => [2, -1],
            FsmDecision::ScrollForward(idx) => [3, idx],
            FsmDecision::SafetyAbort => [4, -1],
        }
    }
}

const FORCE_STOP_VIEW_IDS: &[&str] = &[
    // AOSP / Pixel / Motorola / Sony / NothingOS (Android 11 - 15+)
    "com.android.settings:id/button3",
    "com.android.settings:id/force_stop_button",
    "com.android.settings:id/right_button",
    // Samsung OneUI 4 / 5 / 6 / 7
    "com.android.settings:id/button2_negative",
    "com.android.settings:id/button_force_stop",
    // Xiaomi MIUI / HyperOS
    "com.miui.securitycenter:id/force_stop",
    "com.miui.securitycenter:id/btn_force_stop",
    // ColorOS / RealmeUI / OxygenOS
    "com.oplus.securitypermission:id/force_stop_button",
];

const DIALOG_CONFIRM_VIEW_IDS: &[&str] = &[
    "android:id/button1",
    "com.android.settings:id/button1",
    "miui:id/button1",
    "com.oplus.wirelesssettings:id/coui_alert_dialog_button1",
];

const DIALOG_CANCEL_VIEW_IDS: &[&str] = &[
    "android:id/button2",
    "miui:id/button2",
];

const FORCE_STOP_LABELS: &[&str] = &[
    "buộc dừng",
    "buoc dung",
    "dừng cưỡng bức",
    "tắt cưỡng bức",
    "force stop",
    "force close",
    "endapp",
    "arrêter",
    "forzar detención",
    "beenden",
    "強制停止",
    "强行停止",
    "结束运行",
];

const CONFIRM_LABELS: &[&str] = &[
    "ok",
    "đồng ý",
    "dong y",
    "xác nhận",
    "buộc dừng",
    "buoc dung",
    "force stop",
    "confirm",
    "yes",
    "có",
    "确定",
    "好",
];

const CANCEL_LABELS: &[&str] = &[
    "hủy",
    "huỷ",
    "huy",
    "cancel",
    "không",
    "annuler",
    "abbrechen",
    "取消",
];

/// Hard blocklist: Frostify must NEVER click Uninstall, Clear Data, Clear Storage, or Factory Reset.
const DANGEROUS_KEYWORDS: &[&str] = &[
    "uninstall",
    "gỡ cài đặt",
    "go cai dat",
    "gỡ bỏ",
    "xóa dữ liệu",
    "xoa du lieu",
    "xóa bộ nhớ",
    "clear data",
    "clear storage",
    "clear cache",
    "xóa bộ nhớ đệm",
    "reset",
    "format",
];

pub fn parse_nodes(serialized: &str) -> Vec<UiNode<'_>> {
    let mut nodes = Vec::new();
    for line in serialized.lines() {
        if line.is_empty() {
            continue;
        }
        let mut parts = line.splitn(8, '\t');
        let Some(idx_str) = parts.next() else { continue };
        let Ok(index) = idx_str.parse::<i32>() else { continue };
        let view_id = parts.next().unwrap_or("");
        let class_name = parts.next().unwrap_or("");
        let text = parts.next().unwrap_or("");
        let content_desc = parts.next().unwrap_or("");
        let is_clickable = parts.next().unwrap_or("0") == "1";
        let is_enabled = parts.next().unwrap_or("0") == "1";
        let is_scrollable = parts.next().unwrap_or("0") == "1";

        nodes.push(UiNode {
            index,
            view_id,
            class_name,
            text,
            content_desc,
            is_clickable,
            is_enabled,
            is_scrollable,
        });
    }
    nodes
}

fn is_dangerous_node(node: &UiNode<'_>) -> bool {
    let combined = format!(
        "{} {} {}",
        node.text.to_lowercase(),
        node.content_desc.to_lowercase(),
        node.view_id.to_lowercase()
    );
    DANGEROUS_KEYWORDS.iter().any(|kw| combined.contains(kw))
}

fn matches_any_label(node: &UiNode<'_>, labels: &[&str]) -> bool {
    let t = node.text.trim().to_lowercase();
    let d = node.content_desc.trim().to_lowercase();
    labels.iter().any(|label| {
        (!t.is_empty() && (t == *label || t.contains(label)))
            || (!d.is_empty() && (d == *label || d.contains(label)))
    })
}

fn exact_label_match(node: &UiNode<'_>, labels: &[&str]) -> bool {
    let t = node.text.trim().to_lowercase();
    let d = node.content_desc.trim().to_lowercase();
    labels.iter().any(|label| t == *label || d == *label)
}

fn is_confirm_dialog_present(nodes: &[UiNode<'_>]) -> bool {
    nodes.iter().any(|n| {
        DIALOG_CONFIRM_VIEW_IDS.iter().any(|id| n.view_id.eq_ignore_ascii_case(id))
            || DIALOG_CANCEL_VIEW_IDS.iter().any(|id| n.view_id.eq_ignore_ascii_case(id))
            || exact_label_match(n, CANCEL_LABELS)
    })
}

pub fn decide_step(stage: FsmStage, serialized_nodes: &str, scroll_attempts: i32) -> FsmDecision {
    let nodes = parse_nodes(serialized_nodes);
    if nodes.is_empty() {
        return FsmDecision::Wait;
    }

    // Check if a confirmation dialog is already on screen (handles fast transitions or Stage 1)
    let dialog_on_screen = is_confirm_dialog_present(&nodes);

    if stage == FsmStage::ConfirmDialog || dialog_on_screen {
        // Safety check: if dialog text mentions uninstalling or clearing data, abort immediately!
        let has_dangerous_dialog_prompt = nodes.iter().any(|n| {
            !n.is_clickable && is_dangerous_node(n)
        });
        if has_dangerous_dialog_prompt && dialog_on_screen {
            return FsmDecision::SafetyAbort;
        }

        if dialog_on_screen {
            // 1. Exact View ID match for dialog positive confirm button
            for node in &nodes {
                if DIALOG_CONFIRM_VIEW_IDS
                    .iter()
                    .any(|id| node.view_id.eq_ignore_ascii_case(id))
                    && !is_dangerous_node(node)
                    && node.is_enabled
                {
                    return FsmDecision::ClickNode(node.index);
                }
            }

            // 2. Label match for dialog positive confirm button
            for node in &nodes {
                if exact_label_match(node, CONFIRM_LABELS)
                    && !is_dangerous_node(node)
                    && node.is_clickable
                    && node.is_enabled
                {
                    return FsmDecision::ClickNode(node.index);
                }
            }
        }

        if stage == FsmStage::ConfirmDialog {
            return FsmDecision::Wait;
        }
    }

    // Stage 0: Find "Force stop" / "Buộc dừng" button on App Info screen
    // Priority A: Exact label + known view ID or unambiguous Force Stop label
    for node in &nodes {
        if is_dangerous_node(node) {
            continue;
        }
        let id_matches = FORCE_STOP_VIEW_IDS
            .iter()
            .any(|id| node.view_id.eq_ignore_ascii_case(id));
        let label_matches = matches_any_label(node, FORCE_STOP_LABELS);

        // Require label match if generic ID like `button3` might be reused by OEMs,
        // OR accept dedicated `force_stop` view IDs directly.
        let dedicated_force_stop_id = node.view_id.to_ascii_lowercase().contains("force_stop");

        if label_matches || (id_matches && (label_matches || node.text.is_empty())) || dedicated_force_stop_id {
            if !node.is_enabled {
                return FsmDecision::AlreadyStopped;
            }
            if node.is_clickable {
                return FsmDecision::ClickNode(node.index);
            }
        }
    }

    // If not visible yet and scroll attempts remain, scroll the main Settings container
    if scroll_attempts < 2 {
        if let Some(scrollable) = nodes.iter().find(|n| n.is_scrollable) {
            return FsmDecision::ScrollForward(scrollable.index);
        }
    }

    FsmDecision::Wait
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn clicks_vietnamese_force_stop_button() {
        let tree = "\
0\tcom.android.settings:id/button1\tandroid.widget.Button\tMở\t\t1\t1\t0
1\tcom.android.settings:id/button2\tandroid.widget.Button\tGỡ cài đặt\t\t1\t1\t0
2\tcom.android.settings:id/button3\tandroid.widget.Button\tBuộc dừng\t\t1\t1\t0";

        let decision = decide_step(FsmStage::FindForceStop, tree, 0);
        assert_eq!(decision, FsmDecision::ClickNode(2));
    }

    #[test]
    fn detects_already_stopped_when_disabled() {
        let tree = "\
0\tcom.android.settings:id/button2\tandroid.widget.Button\tGỡ cài đặt\t\t1\t1\t0
1\tcom.android.settings:id/button3\tandroid.widget.Button\tBuộc dừng\t\t1\t0\t0";

        let decision = decide_step(FsmStage::FindForceStop, tree, 0);
        assert_eq!(decision, FsmDecision::AlreadyStopped);
    }

    #[test]
    fn never_clicks_uninstall_even_if_misaligned_id() {
        let tree = "\
0\tcom.android.settings:id/button3\tandroid.widget.Button\tGỡ cài đặt\t\t1\t1\t0";

        let decision = decide_step(FsmStage::FindForceStop, tree, 2);
        assert_eq!(decision, FsmDecision::Wait);
    }

    #[test]
    fn confirms_force_stop_dialog() {
        let dialog_tree = "\
0\tandroid:id/message\tandroid.widget.TextView\tNếu bạn buộc dừng một ứng dụng, ứng dụng có thể hoạt động sai.\t\t0\t1\t0
1\tandroid:id/button2\tandroid.widget.Button\tHủy\t\t1\t1\t0
2\tandroid:id/button1\tandroid.widget.Button\tOK\t\t1\t1\t0";

        let decision = decide_step(FsmStage::ConfirmDialog, dialog_tree, 0);
        assert_eq!(decision, FsmDecision::ClickNode(2));
    }
}
