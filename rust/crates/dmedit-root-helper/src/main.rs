//! Standalone native Rust Root Helper (`dmedit-helper`) for Android / LDPlayer.
//! Replaces fragile BusyBox/Toybox shell parsing with exact JSON output & atomic POSIX writes.

use serde::Serialize;
use std::env;
use std::fs;
use std::path::Path;
use std::process::ExitCode;

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct StatJson {
    name: String,
    full_path: String,
    mode_octal: String,
    uid: u32,
    gid: u32,
    size_bytes: u64,
    is_directory: bool,
    is_symlink: bool,
}

fn main() -> ExitCode {
    let args: Vec<String> = env::args().collect();
    if args.len() < 2 {
        eprintln!("Usage: dmedit-helper <ping|stat <path>|ls <dir>|atomic-write <src> <dst> <mode_octal> <uid> <gid>>");
        return ExitCode::from(2);
    }

    let result = match args[1].as_str() {
        "ping" => {
            println!("ok");
            Ok(())
        }
        "stat" => {
            if args.len() < 3 {
                Err("Missing <path>".into())
            } else {
                cmd_stat(&args[2])
            }
        }
        "ls" => {
            if args.len() < 3 {
                Err("Missing <dir>".into())
            } else {
                cmd_ls(&args[2])
            }
        }
        "atomic-write" => {
            if args.len() < 7 {
                Err("Usage: atomic-write <src> <dst> <mode_octal> <uid> <gid>".into())
            } else {
                cmd_atomic_write(&args[2], &args[3], &args[4], &args[5], &args[6])
            }
        }
        other => Err(format!("Unknown subcommand: {other}")),
    };

    match result {
        Ok(()) => ExitCode::SUCCESS,
        Err(msg) => {
            eprintln!("{msg}");
            ExitCode::FAILURE
        }
    }
}

fn stat_entry(path: &Path) -> Result<StatJson, String> {
    let sym_meta = fs::symlink_metadata(path).map_err(|e| format!("stat failed: {e}"))?;
    let is_symlink = sym_meta.file_type().is_symlink();
    let meta = if is_symlink {
        fs::metadata(path).unwrap_or(sym_meta)
    } else {
        sym_meta
    };

    #[cfg(unix)]
    let (mode_octal, uid, gid) = {
        use std::os::unix::fs::MetadataExt;
        (format!("{:o}", meta.mode() & 0o7777), meta.uid(), meta.gid())
    };
    #[cfg(not(unix))]
    let (mode_octal, uid, gid) = ("660".to_string(), 0u32, 0u32);

    Ok(StatJson {
        name: path
            .file_name()
            .and_then(|s| s.to_str())
            .unwrap_or("")
            .to_string(),
        full_path: path.to_string_lossy().to_string(),
        mode_octal,
        uid,
        gid,
        size_bytes: meta.len(),
        is_directory: meta.is_dir(),
        is_symlink,
    })
}

fn cmd_stat(path: &str) -> Result<(), String> {
    let info = stat_entry(Path::new(path))?;
    let out = serde_json::to_string(&info).map_err(|e| e.to_string())?;
    println!("{out}");
    Ok(())
}

fn cmd_ls(dir: &str) -> Result<(), String> {
    let rd = fs::read_dir(dir).map_err(|e| format!("read_dir failed: {e}"))?;
    let mut items = Vec::new();
    for entry in rd.flatten() {
        if let Ok(info) = stat_entry(&entry.path()) {
            items.push(info);
        }
    }
    let out = serde_json::to_string(&items).map_err(|e| e.to_string())?;
    println!("{out}");
    Ok(())
}

fn cmd_atomic_write(
    src: &str,
    dst: &str,
    mode_octal: &str,
    uid_str: &str,
    gid_str: &str,
) -> Result<(), String> {
    let dst_path = Path::new(dst);
    if let Some(parent) = dst_path.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("mkdir failed: {e}"))?;
    }
    let tmp_path = format!("{dst}.dmedit.{}.tmp", std::process::id());
    let mut input = fs::File::open(src).map_err(|e| format!("source: {e}"))?;
    let mut options = fs::OpenOptions::new();
    options.create_new(true).write(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        options.mode(0o600);
    }
    let mut tmp = options.open(&tmp_path).map_err(|e| format!("stage: {e}"))?;
    let result = (|| -> std::io::Result<()> {
        std::io::copy(&mut input, &mut tmp)?;
        #[cfg(unix)]
        {
            use std::os::fd::AsRawFd;
            use std::os::unix::fs::PermissionsExt;
            let invalid = |_| std::io::Error::from(std::io::ErrorKind::InvalidInput);
            let mode = u32::from_str_radix(mode_octal, 8).map_err(invalid)?;
            let uid = uid_str.parse::<u32>().map_err(invalid)?;
            let gid = gid_str.parse::<u32>().map_err(invalid)?;
            // Apply ownership before mode, as chown can clear permission bits.
            if unsafe { libc::fchown(tmp.as_raw_fd(), uid, gid) } != 0 {
                return Err(std::io::Error::last_os_error());
            }
            tmp.set_permissions(fs::Permissions::from_mode(mode))?;
        }
        #[cfg(not(unix))]
        let _ = (mode_octal, uid_str, gid_str);
        tmp.sync_all()?;
        drop(tmp);
        fs::rename(&tmp_path, dst_path)
    })();
    if result.is_err() {
        let _ = fs::remove_file(&tmp_path);
    }
    result.map_err(|e| format!("atomic write failed: {e}"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn missing_source_does_not_replace_destination() {
        let dir = env::temp_dir().join(format!("dmedit-write-{}", std::process::id()));
        fs::create_dir_all(&dir).unwrap();
        let dst = dir.join("save");
        fs::write(&dst, b"original").unwrap();
        assert!(cmd_atomic_write(dir.join("missing").to_str().unwrap(), dst.to_str().unwrap(),
            "660", "0", "0").is_err());
        assert_eq!(fs::read(&dst).unwrap(), b"original");
        fs::remove_file(dst).unwrap();
        fs::remove_dir(dir).unwrap();
    }
}
