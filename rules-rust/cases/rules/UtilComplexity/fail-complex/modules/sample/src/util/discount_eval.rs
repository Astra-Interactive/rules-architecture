pub(crate) fn compute_discount(
    tier: u8,
    vip: bool,
    promo: bool,
    holiday: bool,
    bulk: bool,
    member: bool,
    repeat: bool,
) -> u32 {
    if vip && promo {
        if holiday || bulk {
            if member && repeat {
                if tier > 5 { 50 } else { 40 }
            } else {
                30
            }
        } else {
            20
        }
    } else {
        10
    }
}
