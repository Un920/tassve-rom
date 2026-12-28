#!/usr/bin/env python3
"""
Milestone 4.6A Master Asset Generator (resvg-py SVG Rasterizer)
Rasterizes authentic Google Material Symbols / Material Design Icons Rounded (24px)
SVG paths cleanly via resvg-py into pixel-snapped LDPI/MDPI PNGs for:
  - SystemUI.apk (status bar icons + tintable QS/footer icons + brightness sun)
  - Keyguard.apk (minimalist padlock + lockscreen cues)
  - TassVELauncher.apk (crisp Material You color squircle badges + TRUE
    transparent-background monochrome foreground glyph masks for ALL apps)

Also generates compiled Android binary npTc 9-patch PNGs where needed.
"""
import io
import os
import sys
import struct
import zlib
import resvg_py
from PIL import Image, ImageDraw

OUT_ROOT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(".", "out_assets")

# Official Google Material Design Icons (Rounded 24x24 optical size) SVG paths
# Sourced from google/material-design-icons / Material Symbols catalog.
PATHS = {
    # Connectivity & Status Bar
    "wifi": "M12.01 21.49L23.64 7c-.45-.34-4.93-4-11.64-4C5.28 3 .81 6.66.36 7l11.63 14.49.01.01.01-.01z",
    "wifi_3": "M12.01 21.49l9.3-11.58C18.92 7.82 15.65 6.5 12 6.5s-6.92 1.32-9.31 3.41l9.32 11.58z",
    "wifi_2": "M12.01 21.49l6.75-8.4C16.92 11.58 14.57 10.67 12 10.67s-4.92.91-6.76 2.42l6.77 8.4z",
    "wifi_1": "M12.01 21.49l4.05-5.04c-1.1-.91-2.51-1.45-4.06-1.45s-2.96.54-4.06 1.45l4.07 5.04z",
    "wifi_off": "M20.06 10.14c.56.46 1.38.42 1.89-.09c.59-.59.55-1.57-.1-2.1c-3.59-2.94-8.2-4.03-12.55-3.26l2.59 2.59c2.89-.03 5.8.92 8.17 2.86m-2.27 1.83c-.78-.57-1.63-1-2.52-1.3l2.95 2.95c.24-.58.1-1.27-.43-1.65m-3.84 4.26a4.28 4.28 0 0 0-3.91 0c-.59.31-.7 1.12-.23 1.59l1.47 1.47c.39.39 1.02.39 1.41 0l1.47-1.47c.49-.47.39-1.28-.21-1.59m5.73 1.67L4.12 2.34a.996.996 0 1 0-1.41 1.41L5.05 6.1c-1.01.5-1.99 1.11-2.89 1.85a1.42 1.42 0 0 0-.1 2.1c.51.51 1.32.56 1.87.1c1-.82 2.1-1.46 3.25-1.93l2.23 2.23c-1.13.3-2.21.8-3.19 1.51c-.69.5-.73 1.51-.13 2.11l.01.01c.49.49 1.26.54 1.83.13a7.14 7.14 0 0 1 3.97-1.29l6.37 6.37c.39.39 1.02.39 1.41 0c.39-.37.39-1 0-1.39",
    "signal_4": "M3.71 21.29h15.9c.77 0 1.39-.62 1.39-1.39V4.0c0-.89-1.08-1.34-1.71-.71L3 19.58c-.63.63-.18 1.71.71 1.71z",
    "signal_off": "M21.29 4.71a.996.996 0 1 0-1.41-1.41L18 5.17V4.33C18 3.6 17.4 3 16.67 3c-.37 0-.72.15-.97.41L4.29 14.79a.996.996 0 0 0 0 1.41c.39.39 1.02.39 1.41 0l13.58-13.58zM3.88 7.12C3.35 7.42 3 8 3 8.67v11c0 .73.6 1.33 1.33 1.33h12.33c.47 0 .89-.25 1.12-.65l-13.9-13.9z",
    "battery_full": "M15 4h-1V3h-4v1H9c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h6c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2z",
    "battery_charging": "M15.67 4H14V2.67C14 2.3 13.7 2 13.33 2h-4.67C8.3 2 8 2.3 8 2.67V4H6.33C5.6 4 5 4.6 5 5.33v15.33C5 21.4 5.6 22 6.33 22h11.33c.74 0 1.34-.6 1.34-1.33V5.33C19 4.6 18.4 4 17.67 4zM12.5 13H11v-3.67c0-.45-.54-.67-.85-.35l-3.2 3.2c-.2.2-.2.51 0 .71L8 14.5V18c0 .55.45 1 1 1h2.15c.2 0 .38-.11.47-.28l.88-1.77c.2-.39-.08-.86-.52-.86z",
    "bluetooth": "M17.71 7.71L12 2h-1v7.59L6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 11 14.41V22h1l5.71-5.71-4.3-4.29 4.3-4.29zM13 5.83l1.88 1.88L13 9.58V5.83zm1.88 10.46L13 18.17v-3.75l1.88 1.88z",
    "bluetooth_off": "M13 5.83l1.88 1.88L13 9.53V5.83zm-.01 12.34V14.5l1.87 1.87-1.87 1.84zM19.3 4.7a.996.996 0 1 0-1.41-1.41l-3.5 3.5L12 4.12c-.59-.59-1.54-.59-2.12 0-.3.29-.44.69-.42 1.09v4.27l-5.3-5.3a.996.996 0 1 0-1.41 1.41l5.47 5.47L3.4 17.89a.996.996 0 1 0 1.41 1.41l3.18-3.18v4.29c0 .73.88 1.1 1.41.58l3.18-3.18 3.5 3.5c.39.39 1.02.39 1.41 0s.39-1.02 0-1.41L5.12 5.12L19.3 4.7z",
    "airplane": "M21 16v-2l-8-5V3.5c0-.83-.67-1.5-1.5-1.5S10 2.67 10 3.5V9l-8 5v2l8-2.5V19l-2 1.5V22l3.5-1 3.5 1v-1.5L13 19v-5.5l8 2.5z",
    "alarm": "M20.17 3.42c-.39-.39-1.02-.39-1.41 0L16.5 5.68C15.1 4.63 13.62 4 12 4c-4.97 0-9 4.03-9 9s4.03 9 9 9s9-4.03 9-9c0-1.62-.63-3.1-1.68-4.5l2.25-2.25c.39-.39.39-1.02 0-1.41zM12 20c-3.87 0-7-3.13-7-7s3.13-7 7-7s7 3.13 7 7s-3.13 7-7 7zm1-11v4c0 .55-.45 1-1 1H9c-.55 0-1-.45-1-1s.45-1 1-1h3V9c0-.55.45-1 1-1s1 .45 1 1z",

    # QS & System UI Controls
    "swap_vert": "M16 17.01V11c0-.55-.45-1-1-1s-1 .45-1 1v6.01h-1.79c-.45 0-.67.54-.35.85l2.79 2.78c.2.2.51.2.71 0l2.79-2.78c.32-.31.09-.85-.35-.85H16zM8.79 3.15L6 5.94c-.32.31-.09.85.35.85H8V13c0 .55.45 1 1 1s1-.45 1-1V6.79h1.79c.45 0 .67-.54.35-.85L9.5 3.15c-.2-.2-.51-.2-.71 0z",
    "volume_up": "M3 10v4c0 .55.45 1 1 1h3l3.29 3.29c.63.63 1.71.18 1.71-.71V6.41c0-.89-1.08-1.34-1.71-.71L7 9H4c-.55 0-1 .45-1 1m13.5 2A4.5 4.5 0 0 0 14 7.97v8.05c1.48-.73 2.5-2.25 2.5-4.02M14 4.45v.2c0 .38.25.71.6.85C17.18 6.53 19 9.06 19 12s-1.82 5.47-4.4 6.5c-.36.14-.6.47-.6.85v.2c0 .63.63 1.07 1.21.85C18.6 19.11 21 15.84 21 12s-2.4-7.11-5.79-8.4c-.58-.23-1.21.22-1.21.85",
    "volume_off": "M4.34 2.93c-.39-.39-1.02-.39-1.41 0-.39.39-.39 1.02 0 1.41l2.05 2.05C4.38 6.86 4 7.89 4 9v6c0 1.1.9 2 2 2h4l4.29 4.29c.63.63 1.71.18 1.71-.71v-4.17l2.37 2.37c-.8.61-1.77 1.02-2.37 1.15-.55.12-1 .58-1 1.15 0 .69.62 1.24 1.3 1.18 1.1-.1 2.22-.64 3.19-1.41l1.55 1.55c.39.39 1.02.39 1.41 0 .39-.39.39-1.02 0-1.41L4.34 2.93zM10 15H6c-.55 0-1-.45-1-1v-4c0-.55.45-1 1-1 .31 0 .6-.14.79-.38L10 12.18V15zm6.5-3c0-1.77-1.02-3.29-2.5-4.03v2.21l2.45 2.45c.03-.2.05-.41.05-.63zM14 5.23c0-.69-.62-1.24-1.3-1.18-.75.07-1.5.39-2.15.86l1.63 1.63c.96-.58 1.82-1.03 1.82-1.31z",
    "vibration": "M0 15h2V9H0v6zm3 3h2V6H3v12zm16-12v12h2V6h-2zm3 3h2V9h-2v6zm-5-9H8c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm0 14H8V7h8v10z",
    "rotate": "M16.48 2.52c.39-.39 1.02-.39 1.41 0l3.59 3.59c.39.39.39 1.02 0 1.41l-3.59 3.59c-.39.39-1.02.39-1.41 0-.39-.39-.39-1.02 0-1.41l1.88-1.88H9.99C6.13 6 3 9.13 3 12.99c0 .55-.45 1-1 1s-1-.45-1-1C1 8.03 5.03 4 9.99 4h8.37l-1.88-1.88c-.39-.39-.39-1.02 0-1.41zM7.52 21.48c-.39.39-1.02.39-1.41 0L2.52 17.89c-.39-.39-.39-1.02 0-1.41l3.59-3.59c.39-.39 1.02-.39 1.41 0 .39.39.39 1.02 0 1.41L5.64 15.38h8.37c3.86 0 6.99-3.13 6.99-6.99 0-.55.45-1 1-1s1 .45 1 1c0 4.96-4.03 8.99-8.99 8.99H5.64l1.88 1.88c.39.39.39 1.02 0 1.41z",
    "settings": "M19.43 12.98c.04-.32.07-.64.07-.98 0-.34-.03-.66-.07-.98l2.11-1.65c.19-.15.24-.42.12-.64l-2-3.46c-.12-.22-.39-.3-.61-.22l-2.49 1c-.52-.4-1.08-.73-1.69-.98l-.38-2.65C14.46 2.18 14.25 2 14 2h-4c-.25 0-.46.18-.49.42l-.38 2.65c-.61.25-1.17.59-1.69.98l-2.49-1c-.23-.09-.49 0-.61.22l-2 3.46c-.13.22-.07.49.12.64l2.11 1.65c-.04.32-.07.65-.07.98 0 .33.03.66.07.98l-2.11 1.65c-.19.15-.24.42-.12.64l2 3.46c.12.22.39.3.61.22l2.49-1c.52.4 1.08.73 1.69.98l.38 2.65c.03.24.24.42.49.42h4c.25 0 .46-.18.49-.42l.38-2.65c.61-.25 1.17-.59 1.69-.98l2.49 1c.23.09.49 0 .61-.22l2-3.46c.12-.22.07-.49-.12-.64l-2.11-1.65zM12 15.5c-1.93 0-3.5-1.57-3.5-3.5s1.57-3.5 3.5-3.5 3.5 1.57 3.5 3.5-1.57 3.5-3.5 3.5z",
    "power": "M13 3c0-.55-.45-1-1-1s-1 .45-1 1v8c0 .55.45 1 1 1s1-.45 1-1V3zm6.34 4.09c-.39-.39-1.02-.39-1.41 0-.39.39-.39 1.02 0 1.41C19.3 9.7 20 10.77 20 12c0 4.41-3.59 8-8 8s-8-3.59-8-8c0-1.23.7-2.3 1.07-2.5.39-.39.39-1.02 0-1.41-.39-.39-1.02-.39-1.41 0C2.78 8.82 2 10.32 2 12c0 5.52 4.48 10 10 10s10-4.48 10-10c0-1.68-.78-3.18-2.66-4.91z",
    "edit": "M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34c-.39-.39-1.02-.39-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z",
    "sun": "M12 7c-2.76 0-5 2.24-5 5s2.24 5 5 5s5-2.24 5-5s-2.24-5-5-5zM2 13h2c.55 0 1-.45 1-1s-.45-1-1-1H2c-.55 0-1 .45-1 1s.45 1 1 1zm18 0h2c.55 0 1-.45 1-1s-.45-1-1-1h-2c-.55 0-1 .45-1 1s.45 1 1 1zM11 2v2c0 .55.45 1 1 1s1-.45 1-1V2c0-.55-.45-1-1-1s-1 .45-1 1zm0 18v2c0 .55.45 1 1 1s1-.45 1-1v-2c0-.55-.45-1-1-1s-1 .45-1 1zM5.99 4.58a.996.996 0 0 0-1.41 0a.996.996 0 0 0 0 1.41l1.06 1.06c.39.39 1.02.39 1.41 0s.39-1.02 0-1.41L5.99 4.58zm12.37 12.37a.996.996 0 0 0-1.41 0a.996.996 0 0 0 0 1.41l1.06 1.06c.39.39 1.02.39 1.41 0a.996.996 0 0 0 0-1.41l-1.06-1.06zm1.06-10.96a.996.996 0 0 0 0-1.41a.996.996 0 0 0-1.41 0l-1.06 1.06c-.39.39-.39 1.02 0 1.41s1.02.39 1.41 0l1.06-1.06zM7.05 18.36a.996.996 0 0 0 0-1.41a.996.996 0 0 0-1.41 0l-1.06 1.06c-.39.39-.39 1.02 0 1.41s1.02.39 1.41 0l1.06-1.06z",
    "dark_mode": "M12.3 2.02c-.52-.07-1 .34-1 .86v.12c0 4.97 4.03 9 9 9h.12c.52 0 .93-.48.86-1c-.62-4.99-4.54-8.91-9.98-9.98zm-2.07 3.5C5.83 6.95 3 10.98 3 15.5C3 20.75 7.25 25 12.5 25c4.52 0 8.55-2.83 9.98-7.23c.18-.54-.25-1.09-.82-1.09h-.19c-4.42 0-8-3.58-8-8c0-.57-.55-1-1.09-.82z",
    "lock": "M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zM9 6c0-1.66 1.34-3 3-3s3 1.34 3 3v2H9V6zm9 14H6V10h12v10zm-6-3c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2z",
    "clear": "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z",
    "delete": "M7 21c0 1.1.9 2 2 2h6c1.1 0 2-.9 2-2V8H7v13zM19 5h-3.5l-1-1h-5l-1 1H5v2h14V5z",
    "search": "M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z",
    "widgets": "M17 11.25V5c0-.55-.45-1-1-1h-6c-.55 0-1 .45-1 1v6.25c-.46.3-.75.82-.75 1.4s.29 1.1.75 1.4V20c0 .55.45 1 1 1h6c.55 0 1-.45 1-1v-5.95c.46-.3.75-.82.75-1.4s-.29-1.1-.75-1.4zM13 19h-2v-5h2v5zm2-10H9V6h6v3z",
    "mic": "M12 15c1.66 0 3-1.34 3-3V6c0-1.66-1.34-3-3-3s-3 1.34-3 3v6c0 1.66 1.34 3 3 3zm5.3-3c0 3-2.54 5.1-5.3 5.1S6.7 15 6.7 12H5c0 3.41 2.72 6.23 6 6.72V22h2v-3.28c3.28-.49 6-3.31 6-6.72h-1.7z",

    # App Icons (true monochrome transparent foreground glyphs)
    "app_phone": "M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z",
    "app_messaging": "M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zM6 9h12c.55 0 1 .45 1 1s-.45 1-1 1H6c-.55 0-1-.45-1-1s.45-1 1-1zm8 5H6c-.55 0-1-.45-1-1s.45-1 1-1h8c.55 0 1 .45 1 1s-.45 1-1 1zm4-6H6c-.55 0-1-.45-1-1s.45-1 1-1h12c.55 0 1 .45 1 1s-.45 1-1 1z",
    "app_browser": "M11.99 2C6.47 2 2 6.47 2 11.99s4.47 9.99 9.99 9.99 9.99-4.47 9.99-9.99S17.51 2 11.99 2zm6.93 6h-2.95c-.32-1.25-.78-2.45-1.38-3.56 1.84.63 3.37 1.91 4.33 3.56zM12 4.04c.83 1.2 1.48 2.53 1.91 3.96H10.09c.43-1.43 1.08-2.76 1.91-3.96zM4.26 14C4.1 13.36 4 12.69 4 12s.1-1.36.26-2h3.38c-.08.66-.14 1.32-.14 2s.06 1.34.14 2H4.26zm.81 2h2.95c.32 1.25.78 2.45 1.38 3.56-1.84-.63-3.37-1.91-4.33-3.56zm2.95-8H5.07c.96-1.65 2.49-2.93 4.33-3.56C8.8 5.55 8.34 6.75 8.02 8zM12 19.96c-.83-1.2-1.48-2.53-1.91-3.96h3.82c-.43 1.43-1.08 2.76-1.91 3.96zM14.34 14H9.66c-.09-.66-.16-1.32-.16-2s.07-1.34.16-2h4.68c.09.66.16 1.32.16 2s-.07 1.34-.16 2zm.25 5.56c.6-1.11 1.06-2.31 1.38-3.56h2.95c-.96 1.65-2.49 2.93-4.33 3.56zM16.36 14c.08-.66.14-1.32.14-2s-.06-1.34-.14-2h3.38c.16.64.26 1.31.26 2s-.1 1.36-.26 2h-3.38z",
    "app_camera": "M9.4 5L7.9 6.7H5c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V8.7c0-1.1-.9-2-2-2h-2.9l-1.5-1.7c-.3-.3-.7-.5-1.1-.5h-5c-.4 0-.8.2-1.1.5zM12 17.2c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z",
    "app_gallery": "M19 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm0 16H5V5h14v14zm-5.04-6.71l-2.75 3.54-1.96-2.36c-.2-.25-.57-.24-.76.01l-2.1 2.76c-.26.34-.02.82.4.82h12.2c.42 0 .66-.48.4-.82l-2.5-3.33c-.2-.27-.59-.27-.79.01z",
    "app_calendar": "M19 3h-1V2c0-.55-.45-1-1-1s-1 .45-1 1v1H8V2c0-.55-.45-1-1-1s-1 .45-1 1v1H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm0 16H5V8h14v11z",
    "app_downloads": "M18 15v3H6v-3H4v3c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2v-3h-2zm-1-4l-1.41-1.41L13 12.17V4h-2v8.17L8.41 9.59 7 11l5 5 5-5z",
    "app_calculator": "M19 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zM6.25 7.72h5v1.5h-5v-1.5zM11.5 16h-2v2H8v-2H6v-1.5h2v-2h1.5v2h2V16zm6.5 1.25h-5v-1.5h5v1.5zm0-2.5h-5v-1.5h5v1.5zm.06-4.14-1.06 1.06-1.41-1.41-1.41 1.41-1.06-1.06 1.41-1.41-1.41-1.41 1.06-1.06 1.41 1.41 1.41-1.41 1.06 1.06-1.41 1.41 1.41 1.41z",
    "app_clock": "M11.99 2C6.47 2 2 6.47 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20c-4.42 0-8-3.58-8-8s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8zm.5-13H11v6l5.25 3.15.75-1.23-4.5-2.67z",
    "app_music": "M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z",
    "app_contacts": "M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v1c0 .55.45 1 1 1h14c.55 0 1-.45 1-1v-1c0-2.66-5.33-4-8-4z",
    "app_settings": "M19.43 12.98c.04-.32.07-.64.07-.98 0-.34-.03-.66-.07-.98l2.11-1.65c.19-.15.24-.42.12-.64l-2-3.46c-.12-.22-.39-.3-.61-.22l-2.49 1c-.52-.4-1.08-.73-1.69-.98l-.38-2.65C14.46 2.18 14.25 2 14 2h-4c-.25 0-.46.18-.49.42l-.38 2.65c-.61.25-1.17.59-1.69.98l-2.49-1c-.23-.09-.49 0-.61.22l-2 3.46c-.13.22-.07.49.12.64l2.11 1.65c-.04.32-.07.65-.07.98 0 .33.03.66.07.98l-2.11 1.65c-.19.15-.24.42-.12.64l2 3.46c.12.22.39.3.61.22l2.49-1c.52.4 1.08.73 1.69.98l.38 2.65c.03.24.24.42.49.42h4c.25 0 .46-.18.49-.42l.38-2.65c.61-.25 1.17-.59 1.69-.98l2.49 1c.23.09.49 0 .61-.22l2-3.46c.12-.22.07-.49-.12-.64l-2.11-1.65zM12 15.5c-1.93 0-3.5-1.57-3.5-3.5s1.57-3.5 3.5-3.5 3.5 1.57 3.5 3.5-1.57 3.5-3.5 3.5z",
    "app_style": "M12 3c-4.97 0-9 4.03-9 9 0 2.12.74 4.07 1.97 5.61.53.68.31 1.65-.48 1.95l-.94.35c-1.3.48-1.02 2.37.45 2.53 1.96.21 3.58-1.09 4.19-2.91.13-.38.53-.61.93-.52 1.34.3 2.76.47 4.21.47 4.97 0 9-4.03 9-9s-4.03-9-9-9zm-5.5 9c-.83 0-1.5-.67-1.5-1.5S5.67 9 6.5 9 8 9.67 8 10.5 7.33 12 6.5 12zm3-4C8.67 8 8 7.33 8 6.5S8.67 5 9.5 5s1.5.67 1.5 1.5S10.33 8 9.5 8zm5 0c-.83 0-1.5-.67-1.5-1.5S13.67 5 14.5 5s1.5.67 1.5 1.5-.67 1.5-1.5 1.5zm3 4c-.83 0-1.5-.67-1.5-1.5S16.67 9 17.5 9s1.5.67 1.5 1.5-.67 1.5-1.5 1.5z",
    "app_email": "M20 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2zm0 4l-8 5-8-5V6l8 5 8-5v2z",
    "app_files": "M20 6h-8l-2-2H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2zm0 12H4V8h16v10z",
    "app_recorder": "M12 15c1.66 0 3-1.34 3-3V6c0-1.66-1.34-3-3-3s-3 1.34-3 3v6c0 1.66 1.34 3 3 3zm5.3-3c0 3-2.54 5.1-5.3 5.1S6.7 15 6.7 12H5c0 3.41 2.72 6.23 6 6.72V22h2v-3.28c3.28-.49 6-3.31 6-6.72h-1.7z",
}

# Material You app icon background colors (clean modern palette matching 02_pixel_preview_3x.png)
APP_COLORS = {
    "phone": ("#2E7D4F", "#FFFFFF"),
    "contacts": ("#3B6EC9", "#FFFFFF"),
    "messaging": ("#1D8A99", "#FFFFFF"),
    "browser": ("#2D7EF7", "#FFFFFF"),
    "camera": ("#6D4CC2", "#FFFFFF"),
    "gallery": ("#D95B38", "#FFFFFF"),
    "clock": ("#4A5E9E", "#FFFFFF"),
    "calculator": ("#2F6E6D", "#FFFFFF"),
    "settings": ("#59606F", "#FFFFFF"),
    "downloads": ("#3D8B4C", "#FFFFFF"),
    "calendar": ("#3482D6", "#FFFFFF"),
    "email": ("#C74A4A", "#FFFFFF"),
    "music": ("#B53E78", "#FFFFFF"),
    "style": ("#7A54C4", "#FFFFFF"),
    "files": ("#3F6CA8", "#FFFFFF"),
    "recorder": ("#C44B3A", "#FFFFFF"),
}


def render_svg(svg_str, width, height):
    png_bytes = resvg_py.svg_to_bytes(svg_string=svg_str, width=width, height=height)
    return Image.open(io.BytesIO(png_bytes)).convert("RGBA")


def render_icon(path_d, size, color="#FFFFFF", pad_frac=0.0, view_box="0 0 24 24"):
    inner = max(1, round(size * (1.0 - 2 * pad_frac)))
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{view_box}" '
        f'width="{inner}" height="{inner}">'
        f'<path d="{path_d}" fill="{color}"/>'
        f'</svg>'
    )
    img = render_svg(svg, inner, inner)
    if inner == size:
        return img
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    ox = (size - inner) // 2
    oy = (size - inner) // 2
    canvas.alpha_composite(img, (ox, oy))
    return canvas


def render_signal_bar(level, size=18, color="#FFFFFF", dim="#66FFFFFF"):
    """Pixel-style solid signal triangle (dim track + solid filled active fraction)."""
    # Exact Pixel rounded right triangle in 24x24
    tri_full = "M3 20.2c-.8 0-1.2-.9-.6-1.5L18.7 2.4c.6-.6 1.5-.2 1.5.6v16c0 .7-.5 1.2-1.2 1.2H3z"
    base = render_icon(tri_full, size, color="#FFFFFF", pad_frac=0.06)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    # Dim background triangle
    dim_alpha = 0x5A
    dim_img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px_b = base.load()
    px_d = dim_img.load()
    for y in range(size):
        for x in range(size):
            a = px_b[x, y][3]
            if a > 0:
                px_d[x, y] = (255, 255, 255, int(a * dim_alpha / 255))
    out.alpha_composite(dim_img)
    if level > 0:
        frac = min(1.0, [0.0, 0.36, 0.54, 0.76, 1.0][min(4, level)])
        cutoff = round(size * (0.06 + 0.88 * frac))
        px_o = out.load()
        for y in range(size):
            for x in range(min(size, cutoff)):
                a = px_b[x, y][3]
                if a > 0:
                    px_o[x, y] = (255, 255, 255, a)
    return out


def render_wifi_bar(level, size=18):
    """Pixel-style solid rounded Wi-Fi fan with dim track + solid filled fan."""
    base = render_icon(PATHS["wifi"], size, color="#FFFFFF", pad_frac=0.06)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    px_b = base.load()
    px_o = out.load()
    for y in range(size):
        for x in range(size):
            a = px_b[x, y][3]
            if a > 0:
                px_o[x, y] = (255, 255, 255, int(a * 0x5A / 255))
    if level > 0:
        key = {1: "wifi_1", 2: "wifi_2", 3: "wifi_3", 4: "wifi"}[min(4, level)]
        fg = render_icon(PATHS[key], size, color="#FFFFFF", pad_frac=0.06)
        out.alpha_composite(fg)
    return out


def render_battery_icon(level_pct, charging=False, w=12, h=18):
    """Clean modern vertical Pixel battery glyph rendered via SVG."""
    cap = '<rect x="9" y="1.5" width="6" height="2.4" rx="1" fill="#FFFFFF"/>'
    body_bg = '<rect x="6.5" y="3.8" width="11" height="18.2" rx="2.0" fill="#FFFFFF" fill-opacity="0.35"/>'
    fill_h = max(2.0, round(18.2 * (level_pct / 100.0), 1))
    fill_y = round(22.0 - fill_h, 1)
    fill_rect = f'<rect x="6.5" y="{fill_y}" width="11" height="{fill_h}" rx="1.8" fill="#FFFFFF"/>'
    bolt = ""
    if charging:
        bolt = '<path d="M13.0 7.0l-3.7 5.8h2.6l-.8 5.0 3.8-6.0h-2.6l.7-4.8z" fill="#121116"/>'
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="{h}" height="{h}">{cap}{body_bg}{fill_rect}{bolt}</svg>'
    full = render_svg(svg, h, h)
    x0 = (h - w) // 2
    return full.crop((x0, 0, x0 + w, h))


def ensure_dir(p):
    os.makedirs(p, exist_ok=True)


def save_png(img, path):
    ensure_dir(os.path.dirname(path))
    img.save(path, "PNG", optimize=True)


def build_systemui_assets(base):
    sb = os.path.join(base, "systemui", "res", "drawable-mdpi-v4")
    qs = os.path.join(base, "systemui", "res", "drawable-mdpi-v4")
    ensure_dir(sb)

    # Status bar mobile signal icons (both 18x18 standard KitKat size)
    for lvl in range(5):
        img = render_signal_bar(lvl, 16)
        save_png(img, os.path.join(sb, f"stat_sys_signal_{lvl}.png"))
        save_png(img, os.path.join(sb, f"stat_sys_signal_{lvl}_fully.png"))
    save_png(render_icon(PATHS["signal_off"], 16, "#FFFFFF", 0.08), os.path.join(sb, "stat_sys_signal_null.png"))
    save_png(render_icon(PATHS["airplane"], 16, "#FFFFFF", 0.06), os.path.join(sb, "stat_sys_signal_flightmode.png"))

    # Status bar Wi-Fi icons
    for lvl in range(5):
        img = render_wifi_bar(lvl, 16)
        save_png(img, os.path.join(sb, f"stat_sys_wifi_signal_{lvl}.png"))
        save_png(img, os.path.join(sb, f"stat_sys_wifi_signal_{lvl}_fully.png"))
    save_png(render_icon(PATHS["wifi_off"], 16, "#FFFFFF", 0.08), os.path.join(sb, "stat_sys_wifi_signal_null.png"))

    # Status bar misc glyphs
    save_png(render_icon(PATHS["alarm"], 15, "#FFFFFF", 0.06), os.path.join(sb, "stat_sys_alarm.png"))
    save_png(render_icon(PATHS["bluetooth"], 15, "#FFFFFF", 0.06), os.path.join(sb, "stat_sys_data_bluetooth.png"))
    save_png(render_icon(PATHS["bluetooth"], 15, "#D0BCFF", 0.06), os.path.join(sb, "stat_sys_data_bluetooth_connected.png"))
    save_png(render_icon(PATHS["volume_off"], 15, "#FFFFFF", 0.06), os.path.join(sb, "stat_sys_ringer_silent.png"))
    save_png(render_icon(PATHS["vibration"], 15, "#FFFFFF", 0.06), os.path.join(sb, "stat_sys_ringer_vibrate.png"))

    # Battery helper icons (SystemUI KitKat also uses BatteryMeterView canvas, plus these stat_sys_* fallback assets)
    save_png(render_battery_icon(100, False, 12, 16), os.path.join(sb, "mp_stat_battery_full.png"))
    save_png(render_battery_icon(60, True, 12, 16), os.path.join(sb, "mp_stat_battery_charging.png"))

    # Tintable QS / footer / editor icons (pure white alpha masks at 24x24px)
    qs_map = {
        "mp_ic_wifi": "wifi",
        "mp_ic_wifi_off": "wifi_off",
        "mp_ic_data": "swap_vert",
        "mp_ic_data_off": "signal_off",
        "mp_ic_sound_on": "volume_up",
        "mp_ic_sound_vibrate": "vibration",
        "mp_ic_sound_silent": "volume_off",
        "mp_ic_rotate": "rotate",
        "mp_ic_bt": "bluetooth",
        "mp_ic_bt_off": "bluetooth_off",
        "mp_ic_airplane": "airplane",
        "mp_ic_battery": "battery_charging",
        "mp_ic_settings": "settings",
        "mp_ic_power": "power",
        "mp_ic_sun": "sun",
        "mp_ic_dark": "dark_mode",
        "mp_ic_edit": "edit",
        "mp_ic_close": "clear",
        "mp_ic_clear": "delete",
        "mp_ic_lock": "lock",
    }
    for fname, key in qs_map.items():
        img = render_icon(PATHS[key], 24, "#FFFFFF", pad_frac=0.06)
        save_png(img, os.path.join(qs, f"{fname}.png"))

    print(f"SystemUI assets written: {len(qs_map) + 21}")


def build_keyguard_assets(base):
    kg = os.path.join(base, "keyguard", "res", "drawable-mdpi-v4")
    ensure_dir(kg)
    save_png(render_icon(PATHS["lock"], 24, "#FFFFFF", pad_frac=0.08), os.path.join(kg, "mp_kg_lock.png"))
    save_png(render_icon(PATHS["lock"], 18, "#FFFFFF", pad_frac=0.08), os.path.join(kg, "ic_lockscreen_lock_normal.png"))
    print("Keyguard assets written: 2")


def build_launcher_assets(base):
    ld = os.path.join(base, "launcher", "res", "drawable-nodpi")
    ensure_dir(ld)

    # Full-color Material You badges (48x48 crisp, launcher applies shape mask cleanly)
    # + TRUE transparent-background monochrome white glyph masks (48x48, pure alpha mask!)
    for name, (bg_hex, fg_hex) in APP_COLORS.items():
        pkey = f"app_{name}"
        if pkey not in PATHS:
            continue
        # Full color
        full = Image.new("RGBA", (48, 48), bg_hex)
        glyph = render_icon(PATHS[pkey], 48, fg_hex, pad_frac=0.20)
        full.alpha_composite(glyph)
        save_png(full, os.path.join(ld, f"ic_app_{name}.png"))

        # TRUE transparent-background monochrome foreground mask (white glyph ONLY, ZERO opaque background!)
        mono = render_icon(PATHS[pkey], 48, "#FFFFFF", pad_frac=0.22)
        save_png(mono, os.path.join(ld, f"ic_mono_{name}.png"))

    # UI control icons for launcher overview / widgets / search / drawer menu
    ui_icons = {
        "ic_ui_search": "search",
        "ic_ui_mic": "mic",
        "ic_ui_widgets": "widgets",
        "ic_ui_palette": "app_style",
        "ic_ui_settings": "settings",
        "ic_ui_delete": "delete",
        "ic_ui_edit": "edit",
        "ic_ui_close": "clear",
    }
    for fname, pkey in ui_icons.items():
        save_png(render_icon(PATHS[pkey], 24, "#FFFFFF", pad_frac=0.06), os.path.join(ld, f"{fname}.png"))

    print(f"Launcher assets written: {len(APP_COLORS) * 2 + len(ui_icons)}")


def main():
    build_systemui_assets(OUT_ROOT)
    build_keyguard_assets(OUT_ROOT)
    build_launcher_assets(OUT_ROOT)
    print("ALL_M4_6A_ASSETS_OK:", OUT_ROOT)


if __name__ == "__main__":
    main()
