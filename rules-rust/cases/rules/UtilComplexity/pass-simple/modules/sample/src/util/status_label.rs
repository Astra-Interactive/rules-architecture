pub(crate) fn format_status_label(code: u8) -> &'static str {
    match code {
        0 => "pending",
        1 => "active",
        2 => "suspended",
        3 => "closed",
        4 => "archived",
        _ => "unknown",
    }
}
