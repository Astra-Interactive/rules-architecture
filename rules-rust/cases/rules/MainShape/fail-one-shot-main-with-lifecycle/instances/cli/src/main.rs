use shop_cli::di::RootModule;
use std::path::PathBuf;
use std::process::ExitCode;

fn main() -> ExitCode {
    let _root_module = RootModule::new(PathBuf::from("config"));
    ExitCode::SUCCESS
}
