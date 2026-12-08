fn single() { if ready { first(); } }
fn with_else() { if ready { first(); second(); } else { other(); } }
fn guarded() { if !ready { return; } first(); second(); }
fn after_statement() { first(); if ready { second(); third(); } }
fn nested() { if outer { if inner { first(); second(); } } }
fn value() -> u32 { if ready { 1 } else { 2 } }
fn closure_body() { consume(|| { if ready { first(); second(); } }); }
