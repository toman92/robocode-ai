#!/usr/bin/env python3
"""Upload a Robocode AI episode bundle to YouTube as unlisted/private drafts.

One-time setup:
  1. Enable YouTube Data API v3 in Google Cloud Console.
  2. Create an OAuth 2.0 Desktop Client and download JSON to video/client_secrets.json.
  3. Run:
       uv run --with google-api-python-client --with google-auth-oauthlib \
         python video/upload_youtube.py --auth
     Select your "Robocode AI Arena" Brand Account channel when prompted.

Upload an episode folder:
  uv run --with google-api-python-client --with google-auth-oauthlib \
    python video/upload_youtube.py video/out/<episode_folder> --privacy unlisted
"""

from __future__ import annotations

import argparse
import json
from datetime import datetime, time, timedelta, timezone
from pathlib import Path
from typing import Any
from zoneinfo import ZoneInfo

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_SECRETS = ROOT / "video" / "client_secrets.json"
DEFAULT_TOKEN = ROOT / "video" / "youtube_token.json"
DEFAULT_SCHEDULE = ROOT / "video" / "publish_schedule.json"
DEFAULT_TZ = "Europe/Dublin"
DEFAULT_HOUR = 9
DEFAULT_MINUTE = 0
SCOPES = ["https://www.googleapis.com/auth/youtube"]


def ensure_playlist(youtube, title: str, description: str = "", privacy_status: str = "public") -> str:
    """Return existing playlist ID matching title, or create a new playlist."""
    resp = youtube.playlists().list(part="snippet", mine=True, maxResults=50).execute()
    for item in resp.get("items", []):
        if item["snippet"]["title"].strip().lower() == title.strip().lower():
            return str(item["id"])
    created = youtube.playlists().insert(
        part="snippet,status",
        body={
            "snippet": {"title": title, "description": description},
            "status": {"privacyStatus": privacy_status},
        },
    ).execute()
    return str(created["id"])


def add_to_playlist(youtube, playlist_id: str, video_id: str) -> None:
    """Add video_id to playlist_id if not already present."""
    resp = youtube.playlistItems().list(part="snippet", playlistId=playlist_id, maxResults=50).execute()
    for item in resp.get("items", []):
        if item["snippet"].get("resourceId", {}).get("videoId") == video_id:
            return
    youtube.playlistItems().insert(
        part="snippet",
        body={
            "snippet": {
                "playlistId": playlist_id,
                "resourceId": {"kind": "youtube#video", "videoId": video_id},
            }
        },
    ).execute()


def set_video_privacy(youtube, video_id: str, privacy_status: str = "public") -> None:
    """Update an existing video's privacyStatus (e.g. unlisted/private -> public)."""
    current = youtube.videos().list(part="status", id=video_id).execute()
    items = current.get("items", [])
    if not items:
        raise ValueError(f"Video not found: {video_id}")
    status = {"privacyStatus": privacy_status, "selfDeclaredMadeForKids": False}
    youtube.videos().update(part="status", body={"id": video_id, "status": status}).execute()


def next_schedule_slot(
    schedule_path: Path = DEFAULT_SCHEDULE,
    tz_name: str = DEFAULT_TZ,
    hour: int = DEFAULT_HOUR,
    minute: int = DEFAULT_MINUTE,
) -> tuple[str, str]:
    """Return (local_date_str, utc_iso_publish_at) for the next 09:00 Irish-time slot."""
    tz = ZoneInfo(tz_name)
    now_local = datetime.now(tz)
    if schedule_path.exists():
        data = json.loads(schedule_path.read_text(encoding="utf-8"))
        last_str = data.get("last_scheduled_date")
    else:
        data = {"timezone": tz_name, "hour": hour, "minute": minute, "episodes": []}
        last_str = None

    if last_str:
        next_date = datetime.strptime(last_str, "%Y-%m-%d").date() + timedelta(days=1)
    else:
        next_date = (now_local + timedelta(days=1)).date()

    local_dt = datetime.combine(next_date, time(hour, minute), tzinfo=tz)
    if local_dt <= now_local:
        next_date = (now_local + timedelta(days=1)).date()
        local_dt = datetime.combine(next_date, time(hour, minute), tzinfo=tz)

    utc_dt = local_dt.astimezone(timezone.utc)
    return next_date.isoformat(), utc_dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def record_schedule_slot(
    schedule_path: Path,
    episode_dir: Path,
    local_date: str,
    publish_at_utc: str,
    receipt: dict[str, Any],
    tz_name: str = DEFAULT_TZ,
) -> None:
    if schedule_path.exists():
        data = json.loads(schedule_path.read_text(encoding="utf-8"))
    else:
        data = {"timezone": tz_name, "hour": DEFAULT_HOUR, "minute": DEFAULT_MINUTE, "episodes": []}
    data["last_scheduled_date"] = local_date
    data.setdefault("episodes", []).append({
        "episode_dir": episode_dir.name,
        "local_date": local_date,
        "publish_at_utc": publish_at_utc,
        "episode_url": receipt.get("episode_url"),
        "short_url": receipt.get("short_url"),
    })
    schedule_path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def get_authenticated_service(secrets_path: Path = DEFAULT_SECRETS, token_path: Path = DEFAULT_TOKEN):
    from google.auth.transport.requests import Request
    from google.oauth2.credentials import Credentials
    from google_auth_oauthlib.flow import InstalledAppFlow
    from googleapiclient.discovery import build

    creds = None
    if token_path.exists():
        creds = Credentials.from_authorized_user_file(str(token_path), SCOPES)
    if not creds or not creds.valid:
        if creds and creds.expired and creds.refresh_token:
            creds.refresh(Request())
        else:
            if not secrets_path.exists():
                raise FileNotFoundError(
                    f"Missing OAuth client secrets: {secrets_path}. "
                    "Download your Desktop OAuth JSON from Google Cloud Console."
                )
            flow = InstalledAppFlow.from_client_secrets_file(str(secrets_path), SCOPES)
            creds = flow.run_local_server(port=0)
        token_path.write_text(creds.to_json(), encoding="utf-8")
    return build("youtube", "v3", credentials=creds)


def find_episode_files(ep_dir: Path) -> dict[str, Path | None]:
    wide = next(iter(sorted(ep_dir.glob("*_episode_16x9.mp4"))), None)
    short = next(iter(sorted(ep_dir.glob("*_short_9x16.mp4"))), None)
    thumb = ep_dir / "thumbnail_16x9.png"
    meta = ep_dir / "metadata.json"
    return {
        "wide": wide,
        "short": short,
        "thumb": thumb if thumb.exists() else None,
        "meta": meta if meta.exists() else None,
    }


def upload_video(
    youtube,
    video_path: Path,
    title: str,
    description: str,
    tags: list[str],
    privacy_status: str = "unlisted",
    category_id: str = "20",  # Gaming
    publish_at: str | None = None,
) -> str:
    from googleapiclient.http import MediaFileUpload

    status: dict[str, Any] = {
        "privacyStatus": "private" if publish_at else privacy_status,
        "selfDeclaredMadeForKids": False,
    }
    if publish_at:
        status["publishAt"] = publish_at

    body = {
        "snippet": {
            "title": title[:100],
            "description": description[:5000],
            "tags": tags[:15],
            "categoryId": category_id,
        },
        "status": status,
    }
    media = MediaFileUpload(str(video_path), chunksize=-1, resumable=True)
    req = youtube.videos().insert(part="snippet,status", body=body, media_body=media)
    response = None
    while response is None:
        _, response = req.next_chunk()
    return str(response["id"])


def upload_episode_bundle(
    ep_dir: Path,
    youtube,
    privacy_status: str = "unlisted",
    include_short: bool = True,
    force: bool = False,
    publish_at: str | None = None,
    auto_schedule: bool = False,
    schedule_path: Path = DEFAULT_SCHEDULE,
) -> dict[str, Any]:
    receipt_path = ep_dir / "youtube_upload.json"
    if receipt_path.exists() and not force:
        existing = json.loads(receipt_path.read_text(encoding="utf-8"))
        print(f"Already uploaded ({receipt_path.name}): {existing}. Pass --force to re-upload.")
        return existing

    local_date: str | None = None
    if auto_schedule and not publish_at:
        local_date, publish_at = next_schedule_slot(schedule_path)
        print(f"🗓️ Auto-scheduled {ep_dir.name} for {local_date} 09:00 {DEFAULT_TZ} ({publish_at})")

    files = find_episode_files(ep_dir)
    if not files["meta"] or not files["wide"]:
        raise FileNotFoundError(f"Episode folder missing metadata.json or *_episode_16x9.mp4: {ep_dir}")

    meta = json.loads(files["meta"].read_text(encoding="utf-8"))
    tags = list(meta.get("tags", ["robocode", "ai", "coding"]))

    effective_privacy = "private" if publish_at else privacy_status
    wide_id = upload_video(
        youtube,
        files["wide"],
        title=meta.get("title", ep_dir.name),
        description=meta.get("description", ""),
        tags=tags,
        privacy_status=effective_privacy,
        publish_at=publish_at,
    )
    wide_url = f"https://youtu.be/{wide_id}"
    label = f"scheduled {publish_at}" if publish_at else effective_privacy
    print(f"✅ Uploaded 16:9 episode ({label}): {wide_url}")

    if files["thumb"]:
        from googleapiclient.http import MediaFileUpload

        youtube.thumbnails().set(
            videoId=wide_id,
            media_body=MediaFileUpload(str(files["thumb"])),
        ).execute()
        print("🖼️ Custom thumbnail applied.")

    receipt: dict[str, Any] = {
        "privacy_status": effective_privacy,
        "episode_video_id": wide_id,
        "episode_url": wide_url,
    }
    if publish_at:
        receipt["publish_at_utc"] = publish_at
    if local_date:
        receipt["local_date"] = local_date

    if include_short and files["short"]:
        short_desc = f"Full battle & strategy breakdown: {wide_url}\n\n{meta.get('description', '')}"
        short_title = meta.get("short_title", f"{meta.get('title', ep_dir.name)[:54]} #Shorts")
        if "#shorts" not in short_title.lower():
            short_title = f"{short_title[:90]} #Shorts"
        short_id = upload_video(
            youtube,
            files["short"],
            title=short_title,
            description=short_desc,
            tags=tags + ["shorts"],
            privacy_status=effective_privacy,
            publish_at=publish_at,
        )
        receipt["short_video_id"] = short_id
        receipt["short_url"] = f"https://youtube.com/shorts/{short_id}"
        print(f"✅ Uploaded 9:16 Short ({label}): {receipt['short_url']}")

    receipt_path.write_text(json.dumps(receipt, indent=2), encoding="utf-8")
    if local_date and publish_at:
        record_schedule_slot(schedule_path, ep_dir, local_date, publish_at, receipt)
    return receipt


def main() -> None:
    parser = argparse.ArgumentParser(description="Upload Robocode AI episodes to YouTube as unlisted/private/scheduled.")
    parser.add_argument("episode_dir", nargs="?", type=Path, help="Episode folder in video/out/")
    parser.add_argument("--auth", action="store_true", help="Run one-time OAuth flow and save token")
    parser.add_argument("--privacy", choices=["private", "unlisted"], default="unlisted")
    parser.add_argument("--auto-schedule", action="store_true", help="Schedule next 09:00 Europe/Dublin slot via video/publish_schedule.json")
    parser.add_argument("--publish-at", type=str, default=None, help="Explicit UTC ISO8601 publishAt timestamp (e.g. 2027-01-01T09:00:00Z)")
    parser.add_argument("--schedule-file", type=Path, default=DEFAULT_SCHEDULE)
    parser.add_argument("--no-short", action="store_true", help="Upload only the 16:9 episode")
    parser.add_argument("--force", action="store_true", help="Re-upload even if youtube_upload.json exists")
    parser.add_argument("--secrets", type=Path, default=DEFAULT_SECRETS)
    parser.add_argument("--token", type=Path, default=DEFAULT_TOKEN)
    args = parser.parse_args()

    youtube = get_authenticated_service(args.secrets, args.token)
    if args.auth:
        print(f"✅ OAuth token saved to {args.token}")
        if not args.episode_dir:
            return
    if not args.episode_dir:
        parser.error("Provide an episode directory or pass --auth.")
    upload_episode_bundle(
        args.episode_dir,
        youtube,
        privacy_status=args.privacy,
        include_short=not args.no_short,
        force=args.force,
        publish_at=args.publish_at,
        auto_schedule=args.auto_schedule,
        schedule_path=args.schedule_file,
    )


if __name__ == "__main__":
    main()
