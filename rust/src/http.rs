use serde_json::Value;
use std::sync::{Mutex, OnceLock};
use std::time::Duration;

static AGENT: OnceLock<ureq::Agent> = OnceLock::new();
static IMAGES: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(true);

/// Lite edition can ask for no image URLs at all (saves several requests per refresh).
pub fn set_images(on: bool) {
    IMAGES.store(on, std::sync::atomic::Ordering::Relaxed);
}

pub fn images() -> bool {
    IMAGES.load(std::sync::atomic::Ordering::Relaxed)
}

static CSRF: Mutex<String> = Mutex::new(String::new());
/// Session cookie for the current call; attached to every request (all worker threads included).
static COOKIE: Mutex<String> = Mutex::new(String::new());

pub fn set_cookie(c: &str) {
    if let Ok(mut g) = COOKIE.lock() {
        *g = c.to_string();
    }
}

fn agent() -> &'static ureq::Agent {
    AGENT.get_or_init(|| {
        ureq::AgentBuilder::new()
            .timeout(Duration::from_secs(15))
            .user_agent("Mozilla/5.0 (Linux; Android 14) RbxEventTracker/1.0")
            .build()
    })
}

/// Percent-encode a query value.
pub fn enc(s: &str) -> String {
    let mut o = String::new();
    for b in s.bytes() {
        if b.is_ascii_alphanumeric() || b"-_.~".contains(&b) {
            o.push(b as char);
        } else {
            o.push_str(&format!("%{:02X}", b));
        }
    }
    o
}

/// Perform a request. The cookie is only ever attached to URLs we build ourselves
/// (all *.roblox.com). Handles Roblox's X-CSRF-TOKEN handshake automatically.
pub fn request(method: &str, url: &str, cookie: Option<&str>, body: Option<&Value>) -> Result<Value, String> {
    if !url.starts_with("https://") || !url.contains(".roblox.com/") {
        return Err("blocked url".into());
    }
    let global = COOKIE.lock().map(|g| g.clone()).unwrap_or_default();
    let cookie: Option<&str> = cookie.filter(|c| !c.is_empty()).or(if global.is_empty() { None } else { Some(global.as_str()) });
    for attempt in 0..2 {
        let mut req = agent().request(method, url);
        if let Some(c) = cookie {
            req = req.set("Cookie", &format!(".ROBLOSECURITY={}", c));
        }
        if method != "GET" {
            let t = CSRF.lock().map(|g| g.clone()).unwrap_or_default();
            if !t.is_empty() {
                req = req.set("x-csrf-token", &t);
            }
        }
        let res = match body {
            Some(b) => req.send_json(b),
            None => req.call(),
        };
        match res {
            Ok(r) => return Ok(r.into_json::<Value>().unwrap_or(Value::Null)),
            Err(ureq::Error::Status(403, r)) if attempt == 0 => {
                if let Some(t) = r.header("x-csrf-token") {
                    if let Ok(mut g) = CSRF.lock() {
                        *g = t.to_string();
                    }
                    continue;
                }
                return Err("HTTP 403".into());
            }
            Err(ureq::Error::Status(code, _)) => return Err(format!("HTTP {code}")),
            Err(e) => return Err(e.to_string()),
        }
    }
    Err("request failed".into())
}
