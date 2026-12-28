#!/usr/bin/env python3
"""
Milestone 4.6B Master SVG Asset Generator (resvg-py)
Rasterizes official Google Material Design Icons Rounded (24px) SVG paths
into pixel-snapped transparent-background PNGs for all 7 rebuilt M3 apps
(Files, Settings, Calculator, Clock, Phone, Contacts, Messages) plus
Launcher icon pack updates (zero solid blobs in monochrome themed mode).
"""
import io
import os
import sys
import resvg_py
from PIL import Image

OUT_ROOT = sys.argv[1] if len(sys.argv) > 1 else "."
TARGET = sys.argv[2] if len(sys.argv) > 2 else "all"

# Official Google Material Design Icons Rounded (24x24) SVG paths
PATHS = {
    # Navigation & Common UI
    "search": "M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z",
    "back": "M15.41 7.41L14 6l-6 6 6 6 1.41-1.41L10.83 12z",
    "chevron_right": "M10 6L8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z",
    "add": "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z",
    "close": "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z",
    "more_vert": "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z",
    "edit": "M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04a1 1 0 0 0 0-1.41l-2.34-2.34a1 1 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z",
    "delete": "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z",
    "share": "M18 16.08c-.76 0-1.44.3-1.96.77L8.91 12.7c.05-.23.09-.46.09-.7s-.04-.47-.09-.7l7.05-4.11c.54.5 1.25.81 2.04.81 1.66 0 3-1.34 3-3s-1.34-3-3-3-3 1.34-3 3c0 .24.04.47.09.7L8.04 9.81C7.5 9.31 6.79 9 6 9c-1.66 0-3 1.34-3 3s1.34 3 3 3c.79 0 1.5-.31 2.04-.81l7.12 4.16c-.05.21-.08.43-.08.65 0 1.61 1.31 2.92 2.92 2.92s2.92-1.31 2.92-2.92-1.31-2.92-2.92-2.92z",
    "info": "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-6h2v6zm0-8h-2V7h2v2z",
    "backspace": "M22 3H7c-.69 0-1.23.35-1.59.88L0 12l5.41 8.11c.36.53.9.89 1.59.89h15c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-3 12.59L17.59 17 14 13.41 10.41 17 9 15.59 12.59 12 9 8.41 10.41 7 14 10.59 17.59 7 19 8.41 15.41 12 19 15.59z",
    "check": "M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z",
    "copy": "M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z",
    "send": "M2.01 21L23 12 2.01 3 2 10l15 2-15 2z",

    # Files Categories & Actions
    "folder": "M10 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z",
    "create_folder": "M20 6h-8l-2-2H4c-1.11 0-1.99.89-1.99 2L2 18c0 1.11.89 2 2 2h16c1.11 0 2-.89 2-2V8c0-1.11-.89-2-2-2zm-1 8h-3v3h-2v-3h-3v-2h3V9h2v3h3v2z",
    "downloads": "M18 15v3H6v-3H4v3c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2v-3h-2zm-1-4l-1.41-1.41L13 12.17V4h-2v8.17L8.41 9.59 7 11l5 5 5-5z",
    "image": "M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 13.5l2.5 3.01L14.5 12l4.5 6H5l3.5-4.5z",
    "video": "M17 10.5V7c0-.55-.45-1-1-1H4c-.55 0-1 .45-1 1v10c0 .55.45 1 1 1h12c.55 0 1-.45 1-1v-3.5l4 4v-11l-4 4z",
    "audio": "M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z",
    "doc": "M14 2H6c-1.1 0-1.99.9-1.99 2L4 20c0 1.1.89 2 1.99 2H18c1.1 0 2-.9 2-2V8l-6-6zm2 16H8v-2h8v2zm0-4H8v-2h8v2zm-3-5V3.5L18.5 9H13z",
    "apk": "M17.6 9.48l1.84-3.18a.63.63 0 0 0-.23-.85.62.62 0 0 0-.85.22l-1.88 3.24a11.43 11.43 0 0 0-8.94 0L5.65 5.67a.62.62 0 0 0-.85-.22.63.63 0 0 0-.23.85l1.84 3.18C3.28 11.2 1.24 14.37 1 18h22c-.24-3.63-2.28-6.8-5.4-8.52zM7 15.25a1.25 1.25 0 1 1 0-2.5 1.25 1.25 0 0 1 0 2.5zm10 0a1.25 1.25 0 1 1 0-2.5 1.25 1.25 0 0 1 0 2.5z",
    "storage": "M2 20h20v-4H2v4zm2-3h2v2H4v-2zM2 4v4h20V4H2zm4 3H4V5h2v2zm-4 7h20v-4H2v4zm2-3h2v2H4v-2z",

    # Settings Categories
    "wifi": "M12.01 21.49L23.64 7c-.45-.34-4.93-4-11.64-4C5.28 3 .81 6.66.36 7l11.63 14.49.01.01.01-.01z",
    "bluetooth": "M17.71 7.71L12 2h-1v7.59L6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 11 14.41V22h1l5.71-5.71-4.3-4.29 4.3-4.29zM13 5.83l1.88 1.88L13 9.58V5.83zm1.88 10.46L13 18.17v-3.75l1.88 1.88z",
    "apps": "M4 8h4V4H4v4zm6 12h4v-4h-4v4zm-6 0h4v-4H4v4zm0-6h4v-4H4v4zm6 0h4v-4h-4v4zm6-10v4h4V4h-4zm-6 4h4V4h-4v4zm6 6h4v-4h-4v4zm0 6h4v-4h-4v4z",
    "battery": "M15.67 4H14V2h-4v2H8.33C7.6 4 7 4.6 7 5.33v15.33C7 21.4 7.6 22 8.33 22h7.33c.74 0 1.34-.6 1.34-1.33V5.33C17 4.6 16.4 4 15.67 4z",
    "volume": "M3 9v6h4l5 5V4L7 9H3zm13.5 3A4.5 4.5 0 0 0 14 7.97v8.05c1.48-.73 2.5-2.25 2.5-4.02zM14 3.23v2.06c2.89.86 5 3.54 5 6.71s-2.11 5.85-5 6.71v2.06c4.01-.91 7-4.49 7-8.77s-2.99-7.86-7-8.77z",
    "display": "M12 7c-2.76 0-5 2.24-5 5s2.24 5 5 5 5-2.24 5-5-2.24-5-5-5zM2 13h2c.55 0 1-.45 1-1s-.45-1-1-1H2c-.55 0-1 .45-1 1s.45 1 1 1zm18 0h2c.55 0 1-.45 1-1s-.45-1-1-1h-2c-.55 0-1 .45-1 1s.45 1 1 1zM11 2v2c0 .55.45 1 1 1s1-.45 1-1V2c0-.55-.45-1-1-1s-1 .45-1 1zm0 18v2c0 .55.45 1 1 1s1-.45 1-1v-2c0-.55-.45-1-1-1s-1 .45-1 1zM5.99 4.58a.996.996 0 0 0-1.41 0 .996.996 0 0 0 0 1.41l1.06 1.06c.39.39 1.02.39 1.41 0s.39-1.02 0-1.41L5.99 4.58zm12.37 12.37a.996.996 0 0 0-1.41 0 .996.996 0 0 0 0 1.41l1.06 1.06c.39.39 1.02.39 1.41 0a.996.996 0 0 0 0-1.41l-1.06-1.06zm1.06-10.96a.996.996 0 0 0 0-1.41.996.996 0 0 0-1.41 0l-1.06 1.06c-.39.39-.39 1.02 0 1.41s1.02.39 1.41 0l1.06-1.06zM7.05 18.36a.996.996 0 0 0 0-1.41.996.996 0 0 0-1.41 0l-1.06 1.06c-.39.39-.39 1.02 0 1.41s1.02.39 1.41 0l1.06-1.06z",
    "palette": "M12 3c-4.97 0-9 4.03-9 9 0 2.12.74 4.07 1.97 5.61.53.68.31 1.65-.48 1.95l-.94.35c-1.3.48-1.02 2.37.45 2.53 1.96.21 3.58-1.09 4.19-2.91.13-.38.53-.61.93-.52 1.34.3 2.76.47 4.21.47 4.97 0 9-4.03 9-9s-4.03-9-9-9zm-5.5 9c-.83 0-1.5-.67-1.5-1.5S5.67 9 6.5 9 8 9.67 8 10.5 7.33 12 6.5 12zm3-4C8.67 8 8 7.33 8 6.5S8.67 5 9.5 5s1.5.67 1.5 1.5S10.33 8 9.5 8zm5 0c-.83 0-1.5-.67-1.5-1.5S13.67 5 14.5 5s1.5.67 1.5 1.5-.67 1.5-1.5 1.5zm3 4c-.83 0-1.5-.67-1.5-1.5S16.67 9 17.5 9s1.5.67 1.5 1.5-.67 1.5-1.5 1.5z",
    "settings": "M19.43 12.98c.04-.32.07-.64.07-.98s-.03-.66-.07-.98l2.11-1.65c.19-.15.24-.42.12-.64l-2-3.46c-.12-.22-.39-.3-.61-.22l-2.49 1c-.52-.4-1.08-.73-1.69-.98l-.38-2.65A.49.49 0 0 0 14 2h-4c-.25 0-.46.18-.49.42l-.38 2.65c-.61.25-1.17.59-1.69.98l-2.49-1c-.23-.09-.49 0-.61.22l-2 3.46c-.13.22-.07.49.12.64l2.11 1.65c-.04.32-.07.65-.07.98s.03.66.07.98l-2.11 1.65c-.19.15-.24.42-.12.64l2 3.46c.12.22.39.3.61.22l2.49-1c.52.4 1.08.73 1.69.98l.38 2.65c.03.24.24.42.49.42h4c.25 0 .46-.18.49-.42l.38-2.65c.61-.25 1.17-.59 1.69-.98l2.49 1c.23.09.49 0 .61-.22l2-3.46c.12-.22.07-.49-.12-.64l-2.11-1.65zM12 15.5c-1.93 0-3.5-1.57-3.5-3.5s1.57-3.5 3.5-3.5 3.5 1.57 3.5 3.5-1.57 3.5-3.5 3.5z",
    "lock": "M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zM9 6c0-1.66 1.34-3 3-3s3 1.34 3 3v2H9V6zm3 11c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2z",
    "phone_android": "M16 1H8C6.34 1 5 2.34 5 4v16c0 1.66 1.34 3 3 3h8c1.66 0 3-1.34 3-3V4c0-1.66-1.34-3-3-3zm-2 20h-4v-1h4v1zm3.25-3H6.75V4h10.5v14z",
    "airplane": "M21 16v-2l-8-5V3.5c0-.83-.67-1.5-1.5-1.5S10 2.67 10 3.5V9l-8 5v2l8-2.5V19l-2 1.5V22l3.5-1 3.5 1v-1.5L13 19v-5.5l8 2.5z",

    # Clock
    "alarm": "M22 5.72l-4.6-3.86-1.29 1.53 4.6 3.86L22 5.72zM7.88 3.39L6.6 1.86 2 5.71l1.29 1.53 4.59-3.85zM12 4c-4.97 0-9 4.03-9 9s4.02 9 9 9a9 9 0 0 0 0-18zm0 16c-3.87 0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7zm.5-13H11v6l4.75 2.85.75-1.23-4-2.37V7z",
    "clock": "M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20c-4.42 0-8-3.58-8-8s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8zm.5-13H11v6l5.25 3.15.75-1.23-4.5-2.67z",
    "timer": "M15 1H9v2h6V1zm-4 13h2V8h-2v6zm8.03-6.61l1.42-1.42c-.43-.51-.9-.99-1.41-1.41l-1.42 1.42A8.962 8.962 0 0 0 12 4c-4.97 0-9 4.03-9 9s4.02 9 9 9 9-4.03 9-9c0-2.12-.74-4.07-1.97-5.61zM12 20c-3.87 0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7z",
    "stopwatch": "M15 1H9v2h6V1zm-3 5a7 7 0 1 0 0 14 7 7 0 0 0 0-14zm0 12a5 5 0 1 1 0-10 5 5 0 0 1 0 10zm1-5h2v-2h-2V9h-2v4z",

    # Phone, Contacts, Messages
    "phone": "M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z",
    "dialpad": "M12 19c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zM6 1c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm12-8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm-6 8c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm6 0c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0-6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm-6 0c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0-6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z",
    "star": "M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z",
    "person": "M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z",
    "person_add": "M15 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm-9-2V7H4v3H1v2h3v3h2v-3h3v-2H6zm9 4c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z",
    "call_in": "M20 5.41L18.59 4 7 15.59V9H5v10h10v-2H8.41z",
    "call_out": "M9 5v2h6.59L4 18.59 5.41 20 17 8.41V15h2V5z",
    "call_missed": "M19.59 7L12 14.59 6.41 9H11V7H3v8h2v-4.59l7 7 9-9z",
    "message": "M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-2 12H6v-2h12v2zm0-3H6V9h12v2zm0-3H6V6h12v2z",
    "chat_add": "M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-3 9h-4v4h-2v-4H7V9h4V5h2v4h4v2z",
    "calculator": "M19 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zM6.25 7.72h5v1.5h-5v-1.5zM11.5 16h-2v2H8v-2H6v-1.5h2v-2h1.5v2h2V16zm6.5 1.25h-5v-1.5h5v1.5zm0-2.5h-5v-1.5h5v1.5zm.06-4.14-1.06 1.06-1.41-1.41-1.41 1.41-1.06-1.06 1.41-1.41-1.41-1.41 1.06-1.06 1.41 1.41 1.41-1.41 1.06 1.06-1.41 1.41 1.41 1.41z",
    "play": "M8 5v14l11-7z",
    "pause": "M6 19h4V5H6v14zm8-14v14h4V5h-4z",
    "refresh": "M17.65 6.35A7.958 7.958 0 0 0 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08A5.99 5.99 0 0 1 12 18c-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z",
}

def render_svg(svg, w, h):
    b = resvg_py.svg_to_bytes(svg_string=svg, width=w, height=h)
    return Image.open(io.BytesIO(b)).convert("RGBA")

def render_glyph(key, size, color="#FFFFFF", pad_frac=0.06):
    inner = max(1, round(size * (1.0 - 2.0 * pad_frac)))
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" '
        f'width="{inner}" height="{inner}">'
        f'<path d="{PATHS[key]}" fill="{color}"/></svg>'
    )
    img = render_svg(svg, inner, inner)
    if inner == size:
        return img
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.alpha_composite(img, ((size - inner) // 2, (size - inner) // 2))
    return canvas

def render_badge(key, bg_hex, fg_hex="#FFFFFF", size=48):
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48" width="{size}" height="{size}">'
        f'<rect x="2" y="2" width="44" height="44" rx="13" fill="{bg_hex}"/>'
        f'<g transform="translate(11,11) scale(1.0833)">'
        f'<path d="{PATHS[key]}" fill="{fg_hex}"/></g></svg>'
    )
    return render_svg(svg, size, size)

def save_png(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, "PNG", optimize=True)

def emit_app_icons(res_dir, icon_key, bg_hex, ui_icons):
    d = os.path.join(res_dir, "drawable-nodpi")
    save_png(render_badge(icon_key, bg_hex, "#FFFFFF", 48), os.path.join(d, "ic_launcher.png"))
    for fname, pkey in ui_icons.items():
        save_png(render_glyph(pkey, 22, "#FFFFFF", 0.06), os.path.join(d, f"{fname}.png"))

def build_files(out):
    emit_app_icons(out, "folder", "#3F6CA8", {
        "ic_search": "search", "ic_back": "back", "ic_more": "more_vert",
        "ic_folder": "folder", "ic_new_folder": "create_folder",
        "ic_downloads": "downloads", "ic_image": "image", "ic_video": "video",
        "ic_audio": "audio", "ic_doc": "doc", "ic_apk": "apk",
        "ic_storage": "storage", "ic_delete": "delete", "ic_edit": "edit",
        "ic_copy": "copy", "ic_share": "share", "ic_info": "info", "ic_close": "close",
    })
    print("ASSETS_FILES_OK")

def build_settings(out):
    emit_app_icons(out, "settings", "#59606F", {
        "ic_search": "search", "ic_back": "back", "ic_chevron": "chevron_right",
        "ic_wifi": "wifi", "ic_bt": "bluetooth", "ic_apps": "apps",
        "ic_battery": "battery", "ic_storage": "storage", "ic_volume": "volume",
        "ic_display": "display", "ic_palette": "palette", "ic_settings": "settings",
        "ic_about": "phone_android", "ic_airplane": "airplane", "ic_lock": "lock",
        "ic_check": "check", "ic_close": "close",
    })
    print("ASSETS_SETTINGS_OK")

def build_calc(out):
    emit_app_icons(out, "calculator", "#2F6E6D", {
        "ic_backspace": "backspace",
    })
    print("ASSETS_CALC_OK")

def build_clock(out):
    emit_app_icons(out, "clock", "#4A5E9E", {
        "ic_alarm": "alarm", "ic_clock": "clock", "ic_timer": "timer",
        "ic_stopwatch": "stopwatch", "ic_add": "add", "ic_play": "play",
        "ic_pause": "pause", "ic_refresh": "refresh", "ic_delete": "delete",
    })
    print("ASSETS_CLOCK_OK")

def build_phone(out):
    emit_app_icons(out, "phone", "#2E7D4F", {
        "ic_star": "star", "ic_recents": "clock", "ic_contacts": "person",
        "ic_dialpad": "dialpad", "ic_phone": "phone", "ic_backspace": "backspace",
        "ic_call_in": "call_in", "ic_call_out": "call_out",
        "ic_call_missed": "call_missed", "ic_search": "search", "ic_close": "close",
        "ic_person_add": "person_add", "ic_message": "message",
    })
    print("ASSETS_PHONE_OK")

def build_contacts(out):
    emit_app_icons(out, "person", "#3B6EC9", {
        "ic_search": "search", "ic_back": "back", "ic_add": "add",
        "ic_edit": "edit", "ic_delete": "delete", "ic_phone": "phone",
        "ic_message": "message", "ic_star": "star", "ic_person": "person",
        "ic_check": "check", "ic_close": "close",
    })
    print("ASSETS_CONTACTS_OK")

def build_messages(out):
    emit_app_icons(out, "message", "#1D8A99", {
        "ic_search": "search", "ic_back": "back", "ic_send": "send",
        "ic_chat_add": "chat_add", "ic_phone": "phone", "ic_delete": "delete",
        "ic_person": "person", "ic_close": "close",
    })
    print("ASSETS_MESSAGES_OK")

def build_launcher_icons(out):
    # Ensure TassVELauncher has crisp Material You color + TRUE transparent monochrome glyphs
    d = os.path.join(out, "drawable-nodpi")
    palette = {
        "files": ("folder", "#3F6CA8"),
        "settings": ("settings", "#59606F"),
        "phone": ("phone", "#2E7D4F"),
        "contacts": ("person", "#3B6EC9"),
        "messaging": ("message", "#1D8A99"),
        "calculator": ("calculator", "#2F6E6D"),
        "clock": ("clock", "#4A5E9E"),
        "style": ("palette", "#7A54C4"),
    }
    for name, (pkey, bg) in palette.items():
        full = Image.new("RGBA", (48, 48), bg)
        full.alpha_composite(render_glyph(pkey, 48, "#FFFFFF", 0.20))
        save_png(full, os.path.join(d, f"ic_app_{name}.png"))
        mono = render_glyph(pkey, 48, "#FFFFFF", 0.22)
        save_png(mono, os.path.join(d, f"ic_mono_{name}.png"))
    print("ASSETS_LAUNCHER_OK")

def main():
    builders = {
        "files": build_files,
        "settings": build_settings,
        "calc": build_calc,
        "clock": build_clock,
        "phone": build_phone,
        "contacts": build_contacts,
        "messages": build_messages,
        "launcher": build_launcher_icons,
    }
    if TARGET == "all":
        for k, fn in builders.items():
            sub = os.path.join(OUT_ROOT, k)
            fn(sub)
    elif TARGET in builders:
        builders[TARGET](OUT_ROOT)
    else:
        raise SystemExit(f"Unknown target: {TARGET}")

if __name__ == "__main__":
    main()
