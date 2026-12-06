use crate::http::{enc, images, request, set_cookie, set_images};
use serde_json::{json, Value};
use std::collections::{HashMap, HashSet};
use std::sync::Mutex;
use std::thread;

type R = Result<Value, String>;

/// Official Roblox event group + "Live on Roblox".
const GROUPS: [(u64, &str); 2] = [(4111519, "event"), (13997470, "live")];

pub fn dispatch(op: &str, args: &str) -> String {
    let a: Value = serde_json::from_str(args).unwrap_or(Value::Null);
    set_cookie(s(&a, "cookie"));
    set_images(a["images"].as_bool().unwrap_or(true));
    let r = match op {
        "games" => games(),
        "checkNew" => check_new(&a),
        "userInfo" => user_info(&a),
        "presence" => presence(&a),
        "badges" => badges(&a),
        "favorites" => favorites(&a),
        "setFavorite" => set_favorite(&a),
        "members" => members(&a),
        "lookup" => lookup(&a),
        "badgeHub" => badge_hub(&a),
        "recentBadges" => recent_badges(&a),
        "media" => media(&a),
        "serverInfo" => server_info(&a),
        "events" => events(&a),
        "headshots" => Ok(json!(headshots(&ids_of(&a, "ids")))),
        _ => Err(format!("unknown op {op}")),
    };
    match r {
        Ok(v) => json!({"ok": true, "data": v}).to_string(),
        Err(e) => json!({"ok": false, "error": e}).to_string(),
    }
}

// ---------- helpers ----------

fn s<'a>(a: &'a Value, k: &str) -> &'a str {
    a[k].as_str().unwrap_or("")
}

fn ids_of(a: &Value, k: &str) -> Vec<u64> {
    a[k].as_array()
        .map(|v| v.iter().filter_map(|x| x.as_u64()).collect())
        .unwrap_or_default()
}

fn join(ids: &[u64]) -> String {
    ids.iter().map(|i| i.to_string()).collect::<Vec<_>>().join(",")
}

fn data_array(v: Result<Value, String>) -> Vec<Value> {
    v.ok().and_then(|v| v["data"].as_array().cloned()).unwrap_or_default()
}

/// Run `f` over chunks of `ids` in parallel threads and concatenate the results.
fn chunked<F>(ids: &[u64], size: usize, f: F) -> Vec<Value>
where
    F: Fn(&[u64]) -> Vec<Value> + Sync,
{
    thread::scope(|sc| {
        let f = &f;
        let hs: Vec<_> = ids.chunks(size).map(|c| sc.spawn(move || f(c))).collect();
        hs.into_iter().flat_map(|h| h.join().unwrap_or_default()).collect()
    })
}

fn headshots(ids: &[u64]) -> HashMap<String, String> {
    if !images() {
        return HashMap::new();
    }
    chunked(ids, 100, |c| {
        data_array(request(
            "GET",
            &format!(
                "https://thumbnails.roblox.com/v1/users/avatar-headshot?userIds={}&size=150x150&format=Png&isCircular=false",
                join(c)
            ),
            None,
            None,
        ))
    })
    .iter()
    .filter_map(|t| Some((t["targetId"].as_u64()?.to_string(), t["imageUrl"].as_str()?.to_string())))
    .collect()
}

// ---------- games ----------

/// Games of every tracked group, de-duplicated, each tagged with its "source". One failing group is tolerated.
fn all_group_games() -> Result<Vec<Value>, String> {
    let mut out: Vec<Value> = vec![];
    let mut seen: HashSet<u64> = HashSet::new();
    let mut first_err: Option<String> = None;
    let mut ok_any = false;
    for (gid, src) in GROUPS {
        match group_games_of(gid) {
            Ok(list) => {
                ok_any = true;
                for mut g in list {
                    if let Some(id) = g["id"].as_u64() {
                        if !seen.insert(id) {
                            continue;
                        }
                    }
                    if let Some(o) = g.as_object_mut() {
                        o.insert("source".into(), json!(src));
                    }
                    out.push(g);
                }
            }
            Err(e) => {
                if first_err.is_none() {
                    first_err = Some(e);
                }
            }
        }
    }
    if !ok_any {
        return Err(first_err.unwrap_or_else(|| "no games".into()));
    }
    Ok(out)
}

fn group_games_of(group: u64) -> Result<Vec<Value>, String> {
    let mut all = vec![];
    let mut cursor = String::new();
    for _ in 0..20 {
        let mut url = format!(
            "https://games.roblox.com/v2/groups/{group}/gamesV2?accessFilter=2&limit=100&sortOrder=Desc"
        );
        if !cursor.is_empty() {
            url.push_str("&cursor=");
            url.push_str(&enc(&cursor));
        }
        let v = request("GET", &url, None, None)?;
        if let Some(d) = v["data"].as_array() {
            all.extend(d.iter().cloned());
        }
        match v["nextPageCursor"].as_str() {
            Some(c) if !c.is_empty() => cursor = c.to_string(),
            _ => break,
        }
    }
    Ok(all)
}

fn games() -> R {
    let base = all_group_games()?;
    let ids: Vec<u64> = base.iter().filter_map(|g| g["id"].as_u64()).collect();
    let (details, thumbs) = thread::scope(|sc| {
        let d = sc.spawn(|| {
            chunked(&ids, 100, |c| {
                data_array(request(
                    "GET",
                    &format!("https://games.roblox.com/v1/games?universeIds={}", join(c)),
                    None,
                    None,
                ))
            })
        });
        let t = sc.spawn(|| {
            if !images() {
                return vec![];
            }
            chunked(&ids, 100, |c| {
                data_array(request(
                    "GET",
                    &format!(
                        "https://thumbnails.roblox.com/v1/games/icons?universeIds={}&returnPolicy=PlaceHolder&size=256x256&format=Png&isCircular=false",
                        join(c)
                    ),
                    None,
                    None,
                ))
            })
        });
        (d.join().unwrap_or_default(), t.join().unwrap_or_default())
    });
    let dm: HashMap<u64, &Value> = details
        .iter()
        .filter_map(|d| d["id"].as_u64().map(|i| (i, d)))
        .collect();
    let tm: HashMap<u64, &str> = thumbs
        .iter()
        .filter_map(|t| Some((t["targetId"].as_u64()?, t["imageUrl"].as_str()?)))
        .collect();
    let out: Vec<Value> = base
        .iter()
        .filter_map(|g| {
            let id = g["id"].as_u64()?;
            let d = dm.get(&id);
            let num = |k: &str| d.map(|d| d[k].as_u64().unwrap_or(0)).unwrap_or(0);
            let place = g["rootPlace"]["id"]
                .as_u64()
                .or_else(|| d.and_then(|d| d["rootPlaceId"].as_u64()))
                .unwrap_or(0);
            Some(json!({
                "id": id,
                "name": g["name"].as_str().unwrap_or(""),
                "description": d.and_then(|d| d["description"].as_str()).or(g["description"].as_str()).unwrap_or(""),
                "placeId": place,
                "created": g["created"].as_str().unwrap_or(""),
                "source": g["source"].as_str().unwrap_or("event"),
                "playing": num("playing"),
                "visits": num("visits"),
                "favorites": num("favoritedCount"),
                "thumb": tm.get(&id).copied().unwrap_or(""),
            }))
        })
        .collect();
    Ok(Value::Array(out))
}

/// Lightweight new-game check: only the group listing, diffed against known ids.
fn check_new(a: &Value) -> R {
    let known: HashSet<u64> = ids_of(a, "known").into_iter().collect();
    let base = all_group_games()?;
    let all: Vec<Value> = base
        .iter()
        .filter_map(|g| {
            Some(json!({
                "id": g["id"].as_u64()?,
                "name": g["name"].as_str().unwrap_or(""),
                "placeId": g["rootPlace"]["id"].as_u64().unwrap_or(0),
            }))
        })
        .collect();
    let new: Vec<&Value> = all
        .iter()
        .filter(|g| !known.contains(&g["id"].as_u64().unwrap_or(0)))
        .collect();
    Ok(json!({"all": all, "new": new}))
}

// ---------- user / presence ----------

fn user_info(a: &Value) -> R {
    let c = s(a, "cookie");
    let u = request("GET", "https://users.roblox.com/v1/users/authenticated", Some(c), None)?;
    let id = u["id"].as_u64().ok_or("not logged in")?;
    let av = headshots(&[id]);
    Ok(json!({
        "id": id,
        "name": u["name"].as_str().unwrap_or(""),
        "displayName": u["displayName"].as_str().unwrap_or(""),
        "avatar": av.get(&id.to_string()).cloned().unwrap_or_default(),
    }))
}

/// Presence for many users, joined against the event-game list.
/// A user is "in an event" when presence type is InGame and the universe or place matches.
fn presence(a: &Value) -> R {
    let c = s(a, "cookie");
    let ids = ids_of(a, "userIds");
    let games = a["games"].as_array().cloned().unwrap_or_default();
    let mut by_u: HashMap<u64, &Value> = HashMap::new();
    let mut by_p: HashMap<u64, &Value> = HashMap::new();
    for g in &games {
        if let Some(i) = g["id"].as_u64() {
            by_u.insert(i, g);
        }
        if let Some(p) = g["placeId"].as_u64() {
            by_p.insert(p, g);
        }
    }
    let err = Mutex::new(String::new());
    let res = chunked(&ids, 50, |ch| {
        match request(
            "POST",
            "https://presence.roblox.com/v1/presence/users",
            Some(c),
            Some(&json!({ "userIds": ch })),
        ) {
            Ok(v) => v["userPresences"].as_array().cloned().unwrap_or_default(),
            Err(e) => {
                if let Ok(mut g) = err.lock() {
                    *g = e;
                }
                vec![]
            }
        }
    });
    if res.is_empty() && !ids.is_empty() {
        return Err(err.into_inner().unwrap_or_default());
    }
    let out: Vec<Value> = res
        .iter()
        .map(|p| {
            let t = p["userPresenceType"].as_u64().unwrap_or(0);
            let place = p["placeId"].as_u64().or(p["rootPlaceId"].as_u64());
            let hit = p["universeId"]
                .as_u64()
                .and_then(|u| by_u.get(&u))
                .or_else(|| p["placeId"].as_u64().and_then(|x| by_p.get(&x)))
                .or_else(|| p["rootPlaceId"].as_u64().and_then(|x| by_p.get(&x)));
            let event = match (t, hit) {
                (2, Some(g)) => json!({
                    "gameId": g["id"],
                    "name": g["name"],
                    "placeId": place.or(g["placeId"].as_u64()),
                    "jobId": p["gameId"],
                }),
                _ => Value::Null,
            };
            json!({
                "userId": p["userId"],
                "online": t > 0 && t != 4,
                "event": event,
            })
        })
        .collect();
    Ok(Value::Array(out))
}

// ---------- badges ----------

fn badges(a: &Value) -> R {
    let u = a["universeId"].as_u64().ok_or("universeId missing")?;
    badges_for(u, a["userId"].as_u64(), true)
}

fn badges_for(u: u64, uid: Option<u64>, icons_wanted: bool) -> R {
    let mut list: Vec<Value> = vec![];
    let mut cursor = String::new();
    for _ in 0..20 {
        let mut url = format!("https://badges.roblox.com/v1/universes/{u}/badges?limit=100&sortOrder=Asc");
        if !cursor.is_empty() {
            url.push_str("&cursor=");
            url.push_str(&enc(&cursor));
        }
        let v = request("GET", &url, None, None)?;
        if let Some(d) = v["data"].as_array() {
            list.extend(d.iter().cloned());
        }
        match v["nextPageCursor"].as_str() {
            Some(c) if !c.is_empty() => cursor = c.to_string(),
            _ => break,
        }
    }
    let ids: Vec<u64> = list.iter().filter_map(|b| b["id"].as_u64()).collect();
    let (icons, awarded) = thread::scope(|sc| {
        let i = sc.spawn(|| {
            if !icons_wanted || !images() {
                return vec![];
            }
            chunked(&ids, 100, |c| {
                data_array(request(
                    "GET",
                    &format!(
                        "https://thumbnails.roblox.com/v1/badges/icons?badgeIds={}&size=150x150&format=Png&isCircular=false",
                        join(c)
                    ),
                    None,
                    None,
                ))
            })
        });
        let w = sc.spawn(|| match uid {
            Some(uid) => chunked(&ids, 100, |c| {
                data_array(request(
                    "GET",
                    &format!("https://badges.roblox.com/v1/users/{uid}/badges/awarded-dates?badgeIds={}", join(c)),
                    None,
                    None,
                ))
            }),
            None => vec![],
        });
        (i.join().unwrap_or_default(), w.join().unwrap_or_default())
    });
    let im: HashMap<u64, &str> = icons
        .iter()
        .filter_map(|t| Some((t["targetId"].as_u64()?, t["imageUrl"].as_str()?)))
        .collect();
    let am: HashMap<u64, &str> = awarded
        .iter()
        .filter_map(|t| Some((t["badgeId"].as_u64()?, t["awardedDate"].as_str().unwrap_or(""))))
        .collect();
    let out: Vec<Value> = list
        .iter()
        .filter_map(|b| {
            let id = b["id"].as_u64()?;
            let got = am.get(&id);
            if b["enabled"].as_bool() == Some(false) && got.is_none() {
                return None; // can no longer be earned
            }
            Some(json!({
                "id": id,
                "name": b["name"].as_str().unwrap_or(""),
                "description": b["description"].as_str().unwrap_or(""),
                "icon": im.get(&id).copied().unwrap_or(""),
                "awarded": got.is_some(),
                "awardedDate": got.copied().unwrap_or(""),
                "winRate": b["statistics"]["winRatePercentage"].as_f64().unwrap_or(0.0),
                "awardedCount": b["statistics"]["pastDayAwardedCount"].as_u64().unwrap_or(0)
                    .max(b["statistics"]["awardedCount"].as_u64().unwrap_or(0)),
            }))
        })
        .collect();
    Ok(Value::Array(out))
}

// ---------- favorites ----------

fn favorites(a: &Value) -> R {
    let c = s(a, "cookie");
    let uid = a["userId"].as_u64().ok_or("userId missing")?;
    let mut out = vec![];
    let mut cursor = String::new();
    for _ in 0..10 {
        let mut url = format!("https://games.roblox.com/v2/users/{uid}/favorite/games?limit=100&sortOrder=Desc");
        if !cursor.is_empty() {
            url.push_str("&cursor=");
            url.push_str(&enc(&cursor));
        }
        let v = request("GET", &url, Some(c), None)?;
        if let Some(d) = v["data"].as_array() {
            out.extend(d.iter().filter_map(|g| g["id"].as_u64()));
        }
        match v["nextPageCursor"].as_str() {
            Some(c) if !c.is_empty() => cursor = c.to_string(),
            _ => break,
        }
    }
    Ok(json!(out))
}

fn set_favorite(a: &Value) -> R {
    let c = s(a, "cookie");
    let u = a["universeId"].as_u64().ok_or("universeId missing")?;
    let fav = a["favorite"].as_bool().unwrap_or(true);
    request(
        "POST",
        &format!("https://games.roblox.com/v1/games/{u}/favorites"),
        Some(c),
        Some(&json!({ "isFavorited": fav })),
    )?;
    Ok(json!(true))
}

// ---------- groups / users ----------

fn members(a: &Value) -> R {
    let g = a["groupId"].as_u64().ok_or("groupId missing")?;
    let mut url = format!("https://groups.roblox.com/v1/groups/{g}/users?limit=100&sortOrder=Asc");
    let cur = s(a, "cursor");
    if !cur.is_empty() {
        url.push_str("&cursor=");
        url.push_str(&enc(cur));
    }
    let v = request("GET", &url, None, None)?;
    let rows = v["data"].as_array().cloned().unwrap_or_default();
    let ids: Vec<u64> = rows.iter().filter_map(|r| r["user"]["userId"].as_u64()).collect();
    let av = headshots(&ids);
    let users: Vec<Value> = rows
        .iter()
        .filter_map(|r| {
            let id = r["user"]["userId"].as_u64()?;
            Some(json!({
                "id": id,
                "name": r["user"]["username"].as_str().unwrap_or(""),
                "displayName": r["user"]["displayName"].as_str().unwrap_or(""),
                "role": r["role"]["name"].as_str().unwrap_or(""),
                "avatar": av.get(&id.to_string()).cloned().unwrap_or_default(),
            }))
        })
        .collect();
    Ok(json!({"users": users, "next": v["nextPageCursor"].as_str().unwrap_or("")}))
}

fn lookup(a: &Value) -> R {
    let q = s(a, "query").trim().trim_start_matches('@');
    if q.is_empty() {
        return Err("Enter a username or ID".into());
    }
    let u = if q.chars().all(|c| c.is_ascii_digit()) {
        request("GET", &format!("https://users.roblox.com/v1/users/{q}"), None, None)?
    } else {
        let v = request(
            "POST",
            "https://users.roblox.com/v1/usernames/users",
            None,
            Some(&json!({"usernames": [q], "excludeBannedUsers": true})),
        )?;
        v["data"].get(0).cloned().ok_or("User not found")?
    };
    let id = u["id"].as_u64().ok_or("User not found")?;
    let av = headshots(&[id]);
    Ok(json!({
        "id": id,
        "name": u["name"].as_str().unwrap_or(""),
        "displayName": u["displayName"].as_str().unwrap_or(""),
        "role": "",
        "avatar": av.get(&id.to_string()).cloned().unwrap_or_default(),
    }))
}

// ---------- badge hub / recent badges / media / servers ----------

/// Badge lists + ownership for many games at once (8 games in parallel to stay polite).
fn badge_hub(a: &Value) -> R {
    let uid = a["userId"].as_u64();
    let us = ids_of(a, "universes");
    let results: Mutex<Vec<Value>> = Mutex::new(vec![]);
    for batch in us.chunks(8) {
        thread::scope(|sc| {
            for &u in batch {
                let results = &results;
                sc.spawn(move || {
                    if let Ok(Value::Array(b)) = badges_for(u, uid, false) {
                        if let Ok(mut g) = results.lock() {
                            g.push(json!({"universeId": u, "badges": b}));
                        }
                    }
                });
            }
        });
    }
    Ok(Value::Array(results.into_inner().unwrap_or_default()))
}

/// The user's most recently earned badges (cheap single request) – used for "badge earned" alerts.
fn recent_badges(a: &Value) -> R {
    let uid = a["userId"].as_u64().ok_or("userId missing")?;
    let v = request(
        "GET",
        &format!("https://badges.roblox.com/v1/users/{uid}/badges?limit=100&sortOrder=Desc"),
        None,
        None,
    )?;
    let out: Vec<Value> = v["data"]
        .as_array()
        .cloned()
        .unwrap_or_default()
        .iter()
        .filter_map(|b| {
            Some(json!({
                "id": b["id"].as_u64()?,
                "name": b["name"].as_str().unwrap_or(""),
                "universeId": b["awardingUniverse"]["id"].as_u64().unwrap_or(0),
                "universeName": b["awardingUniverse"]["name"].as_str().unwrap_or(""),
            }))
        })
        .collect();
    Ok(Value::Array(out))
}

fn media(a: &Value) -> R {
    let u = a["universeId"].as_u64().ok_or("universeId missing")?;
    if !images() {
        return Ok(json!([]));
    }
    let v = request(
        "GET",
        &format!("https://thumbnails.roblox.com/v1/games/multiget/thumbnails?universeIds={u}&countPerUniverse=10&size=768x432&format=Png&isCircular=false"),
        None,
        None,
    )?;
    let urls: Vec<Value> = v["data"][0]["thumbnails"]
        .as_array()
        .cloned()
        .unwrap_or_default()
        .iter()
        .filter(|t| t["state"].as_str() == Some("Completed"))
        .filter_map(|t| t["imageUrl"].as_str().map(|s| json!(s)))
        .collect();
    Ok(Value::Array(urls))
}

/// Best effort: look for a server id in the public server list (private/huge games may not show it).
fn server_info(a: &Value) -> R {
    let place = a["placeId"].as_u64().ok_or("placeId missing")?;
    let job = s(a, "jobId");
    if job.is_empty() {
        return Ok(json!({"found": false}));
    }
    let mut cursor = String::new();
    let mut scanned = 0usize;
    for _ in 0..6 {
        let mut url = format!(
            "https://games.roblox.com/v1/games/{place}/servers/Public?sortOrder=Desc&excludeFullGames=false&limit=100"
        );
        if !cursor.is_empty() {
            url.push_str("&cursor=");
            url.push_str(&enc(&cursor));
        }
        let v = request("GET", &url, None, None)?;
        if let Some(d) = v["data"].as_array() {
            scanned += d.len();
            if let Some(sv) = d.iter().find(|x| x["id"].as_str() == Some(job)) {
                return Ok(json!({"found": true, "playing": sv["playing"], "maxPlayers": sv["maxPlayers"]}));
            }
        }
        match v["nextPageCursor"].as_str() {
            Some(c) if !c.is_empty() => cursor = c.to_string(),
            _ => break,
        }
    }
    Ok(json!({"found": false, "scanned": scanned}))
}

// ---------- virtual events (scheduled in-game events) ----------

/// Scheduled events for many universes. Needs no login. A few at a time to stay under Roblox's rate limit.
fn events(a: &Value) -> R {
    let us = ids_of(a, "universes");
    let results: Mutex<Vec<Value>> = Mutex::new(vec![]);
    let err: Mutex<String> = Mutex::new(String::new());
    for batch in us.chunks(5) {
        thread::scope(|sc| {
            for &u in batch {
                let (results, err) = (&results, &err);
                sc.spawn(move || {
                    let url = format!("https://apis.roblox.com/virtual-events/v1/universes/{u}/virtual-events");
                    match request("GET", &url, None, None) {
                        Ok(v) => {
                            let evs: Vec<Value> = v["data"]
                                .as_array()
                                .cloned()
                                .unwrap_or_default()
                                .iter()
                                .map(|e| {
                                    json!({
                                        "id": e["id"].as_str().map(|s| s.to_string()).unwrap_or_else(|| e["id"].to_string()),
                                        "title": e["displayTitle"].as_str().filter(|s| !s.is_empty()).or(e["title"].as_str()).unwrap_or(""),
                                        "desc": e["displayDescription"].as_str().filter(|s| !s.is_empty()).or(e["description"].as_str()).unwrap_or(""),
                                        "subtitle": e["displaySubtitle"].as_str().filter(|s| !s.is_empty()).or(e["subtitle"].as_str()).unwrap_or(""),
                                        "category": e["eventCategories"][0]["category"].as_str().unwrap_or(""),
                                        "media": e["thumbnails"][0]["mediaId"].clone(),
                                        "placeId": e["placeId"].clone(),
                                        "start": e["eventTime"]["startUtc"].as_str().unwrap_or(""),
                                        "end": e["eventTime"]["endUtc"].as_str().unwrap_or(""),
                                        "host": e["host"]["hostName"].as_str().unwrap_or(""),
                                    })
                                })
                                .collect();
                            if let Ok(mut g) = results.lock() {
                                g.push(json!({"universeId": u, "events": evs}));
                            }
                        }
                        Err(e) => {
                            if let Ok(mut g) = err.lock() {
                                *g = e;
                            }
                        }
                    }
                });
            }
        });
    }
    let e = err.into_inner().unwrap_or_default();
    if e.contains("429") {
        return Err(e); // let the app back off
    }
    let mut r = results.into_inner().unwrap_or_default();
    if r.is_empty() && !e.is_empty() {
        return Err(e);
    }
    // The API returns every event a game ever had. Only fetch banners for current/recent ones.
    let now = now_secs();
    let mut ids: Vec<u64> = vec![];
    for u in r.iter() {
        for ev in u["events"].as_array().into_iter().flatten() {
            let recent = iso_epoch(ev["end"].as_str().unwrap_or("")).map(|t| t + 86_400 >= now).unwrap_or(false);
            if let (true, Some(m)) = (recent, ev["media"].as_u64()) {
                ids.push(m);
            }
        }
    }
    ids.sort_unstable();
    ids.dedup();
    ids.truncate(60);
    if !ids.is_empty() && images() {
        let tm: HashMap<u64, String> = chunked(&ids, 30, |c| {
            data_array(request(
                "GET",
                &format!(
                    "https://thumbnails.roblox.com/v1/assets?assetIds={}&returnPolicy=PlaceHolder&size=768x432&format=Png&isCircular=false",
                    join(c)
                ),
                None,
                None,
            ))
        })
        .iter()
        .filter_map(|t| Some((t["targetId"].as_u64()?, t["imageUrl"].as_str()?.to_string())))
        .collect();
        for u in r.iter_mut() {
            if let Some(arr) = u["events"].as_array_mut() {
                for ev in arr.iter_mut() {
                    if let Some(url) = ev["media"].as_u64().and_then(|m| tm.get(&m)) {
                        ev["thumb"] = json!(url);
                    }
                }
            }
        }
    }
    Ok(Value::Array(r))
}

fn now_secs() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

fn days_from_civil(mut y: i64, m: i64, d: i64) -> i64 {
    y -= (m <= 2) as i64;
    let era = (if y >= 0 { y } else { y - 399 }) / 400;
    let yoe = y - era * 400;
    let mp = (m + 9) % 12;
    let doy = (153 * mp + 2) / 5 + d - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146_097 + doe - 719_468
}

/// "2026-03-28T17:00:26.625+00:00" -> epoch seconds (the API always sends UTC).
fn iso_epoch(s: &str) -> Option<i64> {
    let n = |r: std::ops::Range<usize>| s.get(r)?.parse::<i64>().ok();
    Some(days_from_civil(n(0..4)?, n(5..7)?, n(8..10)?) * 86_400 + n(11..13)? * 3600 + n(14..16)? * 60 + n(17..19)?)
}
