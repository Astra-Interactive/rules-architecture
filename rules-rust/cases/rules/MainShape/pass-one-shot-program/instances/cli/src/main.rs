use shop_cli::di::RootModule;
use std::path::PathBuf;
use std::process::ExitCode;

fn main() -> ExitCode {
    let root_module = RootModule::new(PathBuf::from("config"));
    if root_module.core_module.config_path.exists() {
        ExitCode::SUCCESS
    } else {
        ExitCode::FAILURE
    }
}
