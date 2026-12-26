use shop_core::di::CoreModule;
use std::path::PathBuf;

pub struct RootModule {
    pub core_module: CoreModule,
}

impl RootModule {
    pub fn new(config_path: PathBuf) -> Self {
        let core_module = CoreModule::new(config_path);
        Self { core_module }
    }
}
