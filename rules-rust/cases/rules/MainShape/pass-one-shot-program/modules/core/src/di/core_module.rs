use std::path::PathBuf;

pub struct CoreModule {
    pub config_path: PathBuf,
}

impl CoreModule {
    pub fn new(config_path: PathBuf) -> Self {
        Self { config_path }
    }
}
