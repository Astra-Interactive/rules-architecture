pub(crate) const FIXED_KIND_WORDS: [&str; 11] = [
    "api",
    "model",
    "usecase",
    "util",
    "di",
    "stub",
    "fake",
    "table",
    "entity",
    "database",
    "decorator",
];

pub(crate) const DEFAULT_ROLE_KINDS: [&str; 10] = [
    "policy",
    "strategy",
    "builder",
    "pipeline",
    "codec",
    "parser",
    "formatter",
    "resolver",
    "paginator",
    "spec",
];

pub(crate) const RESERVED_KIND_WORDS: [&str; 2] = ["theme", "composable"];

pub(crate) const FIXED_ENTRY_WORDS: [&str; 8] = [
    "command",
    "event",
    "route",
    "job",
    "service",
    "warmup",
    "migration",
    "error",
];
