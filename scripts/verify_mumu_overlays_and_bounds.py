#!/usr/bin/env python3
"""
Multi-Profile MuMu Automated UI & Window-Insets Bounds Regression Suite for Where-In.

Verifies EVERY screen, full-screen overlay, ModalBottomSheet, Drawer, and floating Dialog
under harsh real-phone conditions:
  - Top + Bottom physical display cutouts (`cutout.emulation.double`, simulating punch-hole
    + bottom gesture/3-button safe inset simultaneously on MuMu)
  - Curved waterfall side edges (`cutout.emulation.waterfall`)
  - Large accessibility font scaling (`font_scale = 1.25`)

For every critical surface, pulls the live Android accessibility hierarchy (`uiautomator dump`)
and mathematically asserts that top chrome clears `topCutoutPx` AND bottom action buttons
clear `screenHeightPx - bottomCutoutPx` (ZERO off-screen clipping), while saving full-res
PNG screenshots for visual inspection.
"""
from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ADB_SERIAL = "127.0.0.1:16384"
PKG = "com.foodagent.app"
ACTIVITY = f"{PKG}/.MainActivity"

DOUBLE_CUTOUT_OVERLAY = "com.android.internal.display.cutout.emulation.double"
WATERFALL_OVERLAY = "com.android.internal.display.cutout.emulation.waterfall"
OVERLAYS = [DOUBLE_CUTOUT_OVERLAY, WATERFALL_OVERLAY]

BOUNDS_RE = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")


def adb(*args: str, input_bytes: bytes | None = None, check: bool = True) -> subprocess.CompletedProcess:
    cmd = ["adb", "-s", ADB_SERIAL, *args]
    return subprocess.run(cmd, input=input_bytes, capture_output=True, check=check)


def adb_shell(cmd_str: str, check: bool = True) -> str:
    res = adb("shell", cmd_str, check=check)
    return res.stdout.decode("utf-8", errors="replace").strip()


def get_display_geometry() -> tuple[int, int, int, int]:
    """Returns (widthPx, heightPx, topCutoutPx, bottomCutoutPx) for portrait orientation."""
    size_out = adb_shell("wm size")
    m_size = re.search(r"(\d+)x(\d+)", size_out)
    width_px, height_px = (int(m_size.group(1)), int(m_size.group(2))) if m_size else (900, 1600)

    disp_out = adb_shell("dumpsys display")
    # Portrait DisplayDeviceInfo: cutout DisplayCutout{insets=Rect(0, 48 - 0, 48) waterfall=...}
    m_cut = re.search(r"cutout\s+DisplayCutout\{insets=Rect\(\d+,\s*(\d+)\s*-\s*\d+,\s*(\d+)\)", disp_out)
    top_cut = int(m_cut.group(1)) if m_cut else 0
    bottom_cut = int(m_cut.group(2)) if m_cut else 0
    return width_px, height_px, top_cut, bottom_cut


def capture_screen(out_path: Path) -> None:
    adb_shell("screencap -p /sdcard/verify_cap.png")
    adb("pull", "/sdcard/verify_cap.png", str(out_path))


def dump_ui_nodes() -> list[dict]:
    adb_shell("rm -f /sdcard/verify_ui.xml")
    adb_shell("uiautomator dump /sdcard/verify_ui.xml", check=False)
    xml_raw = adb("shell", "cat /sdcard/verify_ui.xml", check=False).stdout.decode("utf-8", errors="replace")
    if "<hierarchy" not in xml_raw:
        return []
    xml_raw = xml_raw[xml_raw.index("<hierarchy"):]
    root = ET.fromstring(xml_raw)
    nodes = []
    for elem in root.iter("node"):
        bounds_str = elem.attrib.get("bounds", "")
        m = BOUNDS_RE.match(bounds_str)
        if not m:
            continue
        l, t, r, b = map(int, m.groups())
        nodes.append({
            "text": elem.attrib.get("text", ""),
            "desc": elem.attrib.get("content-desc", ""),
            "clickable": elem.attrib.get("clickable", "false") == "true",
            "l": l, "t": t, "r": r, "b": b,
            "cx": (l + r) // 2, "cy": (t + b) // 2,
        })
    return nodes


def find_node(nodes: list[dict], substr: str) -> dict | None:
    for n in nodes:
        if substr in n["text"] or substr in n["desc"]:
            return n
    return None


def tap_node(nodes: list[dict], substr: str, fallback: tuple[int, int] | None = None) -> tuple[int, int]:
    node = find_node(nodes, substr)
    if node is not None:
        adb_shell(f"input tap {node['cx']} {node['cy']}")
        return node["cx"], node["cy"]
    if fallback is not None:
        adb_shell(f"input tap {fallback[0]} {fallback[1]}")
        return fallback
    raise AssertionError(f"Could not find UI node matching '{substr}' to tap!")


def assert_in_safe_bounds(
    screen_name: str,
    nodes: list[dict],
    label_substr: str,
    height_px: int,
    top_cut_px: int,
    bottom_cut_px: int,
    tolerance_px: int = 4,
) -> dict:
    node = find_node(nodes, label_substr)
    if node is None:
        raise AssertionError(f"[{screen_name}] Missing expected control '{label_substr}' in live UI tree!")
    safe_top = top_cut_px - tolerance_px
    safe_bottom = height_px - bottom_cut_px + tolerance_px
    if node["t"] < safe_top:
        raise AssertionError(
            f"[{screen_name}] Control '{label_substr}' TOP clipped into top cutout! "
            f"node.top={node['t']} < topCutoutPx={top_cut_px} (bounds=[{node['l']},{node['t']}][{node['r']},{node['b']}])"
        )
    if node["b"] > safe_bottom:
        raise AssertionError(
            f"[{screen_name}] Control '{label_substr}' BOTTOM clipped past safe bottom! "
            f"node.bottom={node['b']} > safeBottom={height_px - bottom_cut_px} "
            f"(screenH={height_px}, bottomCutoutPx={bottom_cut_px}, bounds=[{node['l']},{node['t']}][{node['r']},{node['b']}])"
        )
    if node["b"] - node["t"] < 20:
        raise AssertionError(
            f"[{screen_name}] Control '{label_substr}' collapsed height={node['b'] - node['t']}px!"
        )
    print(
        f"  [PASS] {screen_name} | '{label_substr}' bounds=[{node['l']},{node['t']}][{node['r']},{node['b']}] "
        f"(safe Y: {top_cut_px}..{height_px - bottom_cut_px})"
    )
    return node


def seed_demo_data() -> None:
    now_ms = int(time.time() * 1000)
    session = {
        "sessionId": "verify_bounds_suzhou_001",
        "title": "苏州本地人常去的苏式面馆与观前住宿",
        "updatedAt": now_ms,
        "restaurantCount": 2,
        "messages": [
            {
                "id": "m_u_1",
                "role": "USER",
                "content": "看看苏州虎丘和观前街附近高口碑美食和酒店",
                "createdAt": now_ms - 60000,
                "tools": [],
                "restaurants": [],
            },
            {
                "id": "m_a_1",
                "role": "ASSISTANT",
                "content": "## 苏州本地探店与住宿核验结论\n\n已核验小红书、大众点评、携程与高德实测坐标。",
                "createdAt": now_ms - 5000,
                "tools": [],
                "restaurants": [
                    {
                        "id": "dp_tongdexing_01",
                        "rank": 1,
                        "name": "同得兴精品面馆（十全街店）",
                        "category": "苏式面馆",
                        "rating": 4.8,
                        "averagePrice": "¥42",
                        "district": "十全街",
                        "address": "姑苏区十全街624号（近乌鹊桥）",
                        "openingHours": "07:00-13:00",
                        "tel": "0512-65165206",
                        "oneLiner": "苏州老牌白汤面标杆，枫镇大肉面酒酿清香。",
                        "dishes": ["枫镇大肉面", "白汤焖肉面"],
                        "pros": ["白汤清鲜不油腻，酒酿香气正宗"],
                        "cons": ["仅营业至 13:00，建议错峰"],
                        "lat": 31.3005,
                        "lng": 120.6295,
                        "coverUrl": "https://images.unsplash.com/photo-1569718212165-3a8278d5f624?w=800&q=80",
                        "photoUrls": [
                            "https://images.unsplash.com/photo-1569718212165-3a8278d5f624?w=800&q=80",
                            "https://images.unsplash.com/photo-1555126634-323283e090fa?w=800&q=80",
                            "https://images.unsplash.com/photo-1582878826629-29b7ad1cdc43?w=800&q=80",
                        ],
                    },
                    {
                        "id": "dp_yabashengjian_02",
                        "rank": 2,
                        "name": "哑巴生煎（临顿路老店）",
                        "category": "地道小吃",
                        "rating": 4.7,
                        "averagePrice": "¥26",
                        "district": "临顿路·平江",
                        "address": "姑苏区临顿路温家岸12号",
                        "openingHours": "05:30-18:30",
                        "tel": "0512-67208077",
                        "oneLiner": "现包现煎皮薄底脆、微甜爆汁。",
                        "dishes": ["哑巴生煎", "泡泡小馄饨"],
                        "pros": ["生煎出锅频率高"],
                        "cons": ["早高峰需拼桌"],
                        "lat": 31.3142,
                        "lng": 120.6328,
                    },
                ],
                "spatialPlan": {
                    "weather": {"city": "苏州市", "weather": "多云", "temperatureC": 21, "wind": "东南风"},
                    "timeline": [],
                    "routes": [],
                    "matrixCells": [],
                    "hotelCandidates": [
                        {
                            "hotel_id": "ctrip_ji_suzhou_01",
                            "name": "全季酒店（苏州观前街平江路店）",
                            "brand": "华住·全季 4.0",
                            "rating": 4.9,
                            "review_count": 1842,
                            "price": 198,
                            "within_budget": True,
                            "year_label": "2024年开业",
                            "zone": "观前街·平江路",
                            "address": "姑苏区临顿路108号",
                            "longitude": 120.6316,
                            "latitude": 31.3114,
                            "has_king_bed": True,
                            "has_twin_bed": True,
                            "review_pros": ["2024 新装隔音优秀"],
                            "review_caveats": ["周五晚房态紧张"],
                        }
                    ],
                    "markers": [
                        {
                            "id": "ctrip_ji_suzhou_01",
                            "order": 1,
                            "name": "全季酒店（观前街平江路店）",
                            "kind": "hotel",
                            "lng": 120.6316,
                            "lat": 31.3114,
                            "address": "姑苏区临顿路108号",
                            "openingHours": "24小时前台",
                            "rating": 4.9,
                            "price": "¥198",
                            "badge": "起点酒店",
                            "turnIndex": 1,
                            "turnLabel": "看看苏州美食与酒店",
                        },
                        {
                            "id": "dp_tongdexing_01",
                            "order": 2,
                            "name": "同得兴精品面馆（十全街店）",
                            "kind": "restaurant",
                            "lng": 120.6295,
                            "lat": 31.3005,
                            "address": "姑苏区十全街624号（近乌鹊桥）",
                            "openingHours": "07:00-13:00",
                            "rating": 4.8,
                            "price": "¥42",
                            "badge": "首选面馆",
                            "turnIndex": 1,
                            "turnLabel": "看看苏州美食与酒店",
                        },
                        {
                            "id": "dp_songhelou_03",
                            "order": 3,
                            "name": "松鹤楼面馆（观前街店）",
                            "kind": "restaurant",
                            "lng": 120.6258,
                            "lat": 31.3135,
                            "address": "姑苏区观前街太监弄72号",
                            "openingHours": "07:30-21:00",
                            "rating": 4.6,
                            "price": "¥58",
                            "badge": "老字号",
                            "turnIndex": 1,
                            "turnLabel": "看看苏州美食与酒店",
                        },
                        {
                            "id": "dp_yuxingji_04",
                            "order": 4,
                            "name": "裕兴记面馆（西北街店）",
                            "kind": "restaurant",
                            "lng": 120.6272,
                            "lat": 31.3248,
                            "address": "姑苏区西北街11号",
                            "openingHours": "06:30-19:30",
                            "rating": 4.7,
                            "price": "¥48",
                            "badge": "三虾面",
                            "turnIndex": 1,
                            "turnLabel": "看看苏州美食与酒店",
                        },
                        {
                            "id": "dp_zhuhongxing_05",
                            "order": 5,
                            "name": "朱鸿兴面馆（宫巷店）",
                            "kind": "restaurant",
                            "lng": 120.6234,
                            "lat": 31.3122,
                            "address": "姑苏区宫巷108号",
                            "openingHours": "06:00-20:00",
                            "rating": 4.5,
                            "price": "¥35",
                            "badge": "焖肉面",
                            "turnIndex": 1,
                            "turnLabel": "看看苏州美食与酒店",
                        },
                        {
                            "id": "dp_xiesanbao_06",
                            "order": 6,
                            "name": "蟹叁寳蟹黄捞饭（平江路店）",
                            "kind": "restaurant",
                            "lng": 120.6346,
                            "lat": 31.3168,
                            "address": "姑苏区平江路142号",
                            "openingHours": "10:30-21:30",
                            "rating": 4.8,
                            "price": "¥96",
                            "badge": "蟹黄面",
                            "turnIndex": 1,
                            "turnLabel": "看看苏州美食与酒店",
                        },
                    ],
                },
            },
        ],
    }
    pinboard = [
        {
            "id": "ctrip_ji_suzhou_01",
            "name": "全季酒店（苏州观前街平江路店）",
            "category": "华住·全季 4.0",
            "rating": 4.9,
            "averagePrice": "¥198",
            "district": "观前街·平江路",
            "address": "姑苏区临顿路108号",
            "openingHours": "24小时前台",
            "lat": 31.3114,
            "lng": 120.6316,
            "pinnedAt": now_ms - 2000,
            "kind": "hotel",
            "brand": "华住·全季 4.0",
            "yearLabel": "2024年开业",
        },
        {
            "id": "dp_tongdexing_01",
            "name": "同得兴精品面馆（十全街店）",
            "category": "苏式面馆",
            "rating": 4.8,
            "averagePrice": "¥42",
            "district": "十全街",
            "address": "姑苏区十全街624号",
            "openingHours": "07:00-13:00",
            "lat": 31.3005,
            "lng": 120.6295,
            "pinnedAt": now_ms - 1000,
            "kind": "restaurant",
            "coverUrl": "https://images.unsplash.com/photo-1569718212165-3a8278d5f624?w=800&q=80",
        },
    ]
    adb(
        "shell",
        f"run-as {PKG} sh -c 'cat > files/food_agent_store/sessions/verify_bounds_suzhou_001.json'",
        input_bytes=json.dumps(session, ensure_ascii=False).encode("utf-8"),
    )
    adb(
        "shell",
        f"run-as {PKG} sh -c 'cat > files/food_agent_store/pinboard.json'",
        input_bytes=json.dumps(pinboard, ensure_ascii=False).encode("utf-8"),
    )


def cleanup_device() -> None:
    for ov in OVERLAYS:
        adb_shell(f"cmd overlay disable {ov}", check=False)
    adb_shell("settings put system font_scale 1.0", check=False)
    adb_shell("rm -f /sdcard/verify_cap.png /sdcard/verify_ui.xml", check=False)
    adb_shell(
        f"run-as {PKG} rm -f files/food_agent_store/sessions/verify_bounds_suzhou_001.json files/food_agent_store/pinboard.json",
        check=False,
    )


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--apk", default="", help="Optional APK path to install before running")
    parser.add_argument("--out-dir", required=True, help="Directory to save verification screenshots")
    parser.add_argument("--font-scale", type=float, default=1.25, help="Stress font_scale (default 1.25)")
    args = parser.parse_args()

    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    try:
        if args.apk:
            print(f"Installing {args.apk} ...")
            adb("install", "-r", args.apk)

        seed_demo_data()

        print(f"Enabling harsh real-phone profile: {DOUBLE_CUTOUT_OVERLAY} + font_scale={args.font_scale}")
        adb_shell("settings put system accelerometer_rotation 0")
        adb_shell("settings put system user_rotation 0")
        adb_shell(f"cmd overlay enable-exclusive {DOUBLE_CUTOUT_OVERLAY}")
        adb_shell(f"settings put system font_scale {args.font_scale}")
        time.sleep(1.8)

        w, h, top_cut, bot_cut = get_display_geometry()
        print(f"Display geometry: {w}x{h} | topCutout={top_cut}px | bottomCutout={bot_cut}px")
        if top_cut <= 0 or bot_cut <= 0:
            raise AssertionError(
                f"Expected non-zero top & bottom cutouts under double overlay, got top={top_cut}, bottom={bot_cut}"
            )

        # Launch app cleanly and wait for first Compose frame
        adb_shell(f"am force-stop {PKG}")
        adb_shell(f"am start -W -f 0x10008000 -n {ACTIVITY}")
        nodes = []
        for _ in range(10):
            time.sleep(1.0)
            nodes = dump_ui_nodes()
            if find_node(nodes, "去哪吃") is not None or find_node(nodes, "恢复") is not None:
                break

        # 0. Welcome Screen -> Resume Suzhou Session
        capture_screen(out_dir / "stress_01_welcome.png")
        assert_in_safe_bounds("Welcome", nodes, "食途", h, top_cut, bot_cut)
        assert_in_safe_bounds("Welcome", nodes, "恢复", h, top_cut, bot_cut)
        tap_node(nodes, "恢复")
        time.sleep(1.2)

        # 1. Overview & History Drawer
        nodes = dump_ui_nodes()
        assert_in_safe_bounds("Overview", nodes, "地图", h, top_cut, bot_cut)
        tap_node(nodes, "历史会话", fallback=(74, top_cut + 56))
        time.sleep(1.0)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_02_drawer.png")
        assert_in_safe_bounds("HistoryDrawer", nodes, "开启新对话", h, top_cut, bot_cut)
        assert_in_safe_bounds("HistoryDrawer", nodes, "关于食途", h, top_cut, bot_cut)
        adb_shell("input keyevent 4")
        time.sleep(0.7)

        # 2. Full-Screen Dual-Mode Map Explorer (THE CORE REGRESSION TEST + PILL AUTO-SCROLL SYNC!)
        nodes = dump_ui_nodes()
        tap_node(nodes, "地图")
        time.sleep(2.4)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_03_map.png")
        assert_in_safe_bounds("MapExplorer", nodes, "返回对话", h, top_cut, bot_cut)
        assert_in_safe_bounds("MapExplorer", nodes, "对话全部", h, top_cut, bot_cut)
        assert_in_safe_bounds("MapExplorer", nodes, "已预选", h, top_cut, bot_cut)
        nav_btn = assert_in_safe_bounds("MapExplorer", nodes, "导航", h, top_cut, bot_cut)

        # Swipe the bottom HorizontalPager card left 4 times and verify top shop-name pill strip auto-scrolls!
        card_swipe_y = max(top_cut + 200, nav_btn["t"] - 110)
        for _ in range(4):
            adb_shell(f"input swipe {int(w * 0.84)} {card_swipe_y} {int(w * 0.14)} {card_swipe_y} 240")
            time.sleep(0.65)
        time.sleep(0.5)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_03b_map_card_swiped.png")
        assert_in_safe_bounds("MapExplorerSwiped", nodes, "5 / ", h, top_cut, bot_cut)
        # Verify the 5th shop's pill in the top sequence strip scrolled into the visible horizontal viewport!
        pill_candidates = [
            n for n in nodes
            if ("松鹤楼" in n["text"] or "裕兴记" in n["text"] or "朱鸿兴" in n["text"] or "蟹叁寳" in n["text"])
            and n["b"] < card_swipe_y
        ]
        if not pill_candidates:
            raise AssertionError("[MapExplorerSwiped] Top shop-name pill strip did NOT auto-scroll to reveal card #5's pill!")
        top_pill = pill_candidates[-1]
        if top_pill["l"] < 0 or top_pill["r"] > w:
            raise AssertionError(f"[MapExplorerSwiped] Scrolled pill out of horizontal bounds: {top_pill}")
        print(
            f"  [PASS] MapExplorerPillAutoScroll | '{top_pill['text']}' centered at X={top_pill['l']}..{top_pill['r']} (screenW={w})"
        )

        # 3. NavigationActionSheet opened FROM Map Explorer
        tap_node(nodes, "导航")
        time.sleep(1.0)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_04_map_nav_sheet.png")
        assert_in_safe_bounds("MapNavActionSheet", nodes, "高德驾车", h, top_cut, bot_cut)
        assert_in_safe_bounds("MapNavActionSheet", nodes, "取消", h, top_cut, bot_cut)
        adb_shell("input keyevent 4")  # close nav sheet
        time.sleep(0.6)
        adb_shell("input keyevent 4")  # BackHandler closes map!
        time.sleep(0.8)

        # 4. Pinboard Bottom Sheet (ModalBottomSheet + Responsive Pager + Bottom CTA)
        nodes = dump_ui_nodes()
        tap_node(nodes, "预选")
        time.sleep(1.1)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_05_pinboard.png")
        assert_in_safe_bounds("PinboardSheet", nodes, "预选排程车", h, top_cut, bot_cut)
        assert_in_safe_bounds("PinboardSheet", nodes, "交给 Agent", h, top_cut, bot_cut)
        adb_shell("input keyevent 4")
        time.sleep(0.7)

        # 5. Settings 7-Tab Bottom Sheet + Diagnostic Log Viewer Dialog + QR Login Modal
        nodes = dump_ui_nodes()
        tap_node(nodes, "配置", fallback=(w - 110, top_cut + 70))
        time.sleep(1.1)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_06_settings.png")
        assert_in_safe_bounds("SettingsSheet", nodes, "端侧工作台配置", h, top_cut, bot_cut)
        assert_in_safe_bounds("SettingsSheet", nodes, "保存", h, top_cut, bot_cut)

        # Open QR Login Modal from Settings -> 口碑源 -> 扫码 / 验证
        tap_node(nodes, "扫码 / 验证")
        time.sleep(1.8)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_07_qrauth.png")
        assert_in_safe_bounds("QrLoginModal", nodes, "桌面登录与验证", h, top_cut, bot_cut)
        assert_in_safe_bounds("QrLoginModal", nodes, "收起窗口", h, top_cut, bot_cut)
        adb_shell("input keyevent 4")
        time.sleep(0.8)

        # Open Settings -> 诊断缓存 -> 在线筛选预览 (DiagnosticLogViewerDialog)
        nodes = dump_ui_nodes()
        if find_node(nodes, "端侧工作台配置") is None:
            tap_node(nodes, "配置", fallback=(w - 110, top_cut + 70))
            time.sleep(1.0)
            nodes = dump_ui_nodes()
        if find_node(nodes, "诊断") is None:
            tab_anchor = find_node(nodes, "口碑源") or find_node(nodes, "大模型")
            tab_y = tab_anchor["cy"] if tab_anchor else int(h * 0.45)
            adb_shell(f"input swipe {int(w * 0.85)} {tab_y} {int(w * 0.15)} {tab_y} 240")
            time.sleep(0.7)
            nodes = dump_ui_nodes()
        tap_node(nodes, "诊断")
        time.sleep(0.8)
        nodes = dump_ui_nodes()
        tap_node(nodes, "在线筛选预览")
        time.sleep(1.0)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_08_logs_dialog.png")
        assert_in_safe_bounds("DiagnosticLogDialog", nodes, "脱敏调试与诊断日志", h, top_cut, bot_cut)
        assert_in_safe_bounds("DiagnosticLogDialog", nodes, "复制当前", h, top_cut, bot_cut)
        assert_in_safe_bounds("DiagnosticLogDialog", nodes, "导出分享全量包", h, top_cut, bot_cut)
        adb_shell("input keyevent 4")
        time.sleep(0.6)
        adb_shell("input keyevent 4")
        time.sleep(0.6)

        # 6. Shops Tab -> Real Thumbnail + Multi-Photo Carousel + Lightbox + Honest Empty-Photo Placeholder
        nodes = dump_ui_nodes()
        tap_node(nodes, "门店 2")
        time.sleep(2.2)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_08b_shops_list.png")
        tap_node(nodes, "同得兴")
        time.sleep(2.2)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_09_shop_detail.png")
        assert_in_safe_bounds("ShopDetailSheet", nodes, "同得兴", h, top_cut, bot_cut)
        album_pill = assert_in_safe_bounds("ShopDetailMultiPhoto", nodes, "1 / 3 相册", h, top_cut, bot_cut)

        # Swipe carousel horizontally to slide 2/3
        swipe_y = max(top_cut + 120, album_pill["t"] - 90)
        adb_shell(f"input swipe {int(w * 0.80)} {swipe_y} {int(w * 0.18)} {swipe_y} 260")
        time.sleep(1.2)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_09a_shop_detail_slide2.png")
        album_pill_2 = assert_in_safe_bounds("ShopDetailSlide2", nodes, "2 / 3 相册", h, top_cut, bot_cut)

        # Tap album pill to open full-screen ShopPhotoLightboxDialog
        adb_shell(f"input tap {album_pill_2['cx']} {album_pill_2['cy']}")
        time.sleep(1.4)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_09c_photo_lightbox.png")
        assert_in_safe_bounds("ShopPhotoLightbox", nodes, "实拍相册", h, top_cut, bot_cut)
        assert_in_safe_bounds("ShopPhotoLightbox", nodes, "关闭相册", h, top_cut, bot_cut)
        adb_shell("input keyevent 4")
        time.sleep(0.7)

        # Scroll ShopDetailSheet to bottom & assert primary CTA clears bottom cutout!
        adb_shell(f"input swipe {w // 2} {int(h * 0.75)} {w // 2} {int(h * 0.25)} 300")
        time.sleep(0.8)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_09b_shop_detail_bottom.png")
        assert_in_safe_bounds("ShopDetailSheetBottom", nodes, "前往预选排程车", h, top_cut, bot_cut)
        adb_shell("input keyevent 4")
        time.sleep(0.7)

        # Verify honest 0-photo placeholder on second shop (zero misleading baozi stock photo!)
        nodes = dump_ui_nodes()
        tap_node(nodes, "哑巴生煎")
        time.sleep(1.1)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_09d_shop_detail_nophoto.png")
        assert_in_safe_bounds("ShopDetailNoPhoto", nodes, "去大众点评查看真实封面与相册", h, top_cut, bot_cut)
        adb_shell("input keyevent 4")
        time.sleep(0.6)

        # 7. Waterfall Curved-Edge Profile Verification on Map Explorer
        print(f"\nSwitching to curved-edge waterfall profile: {WATERFALL_OVERLAY}")
        adb_shell(f"cmd overlay enable-exclusive {WATERFALL_OVERLAY}")
        time.sleep(1.5)
        adb_shell(f"am force-stop {PKG}")
        adb_shell(f"am start -W -f 0x10008000 -n {ACTIVITY}")
        nodes = []
        for _ in range(10):
            time.sleep(1.0)
            nodes = dump_ui_nodes()
            if find_node(nodes, "恢复") is not None:
                break
        tap_node(nodes, "恢复")
        time.sleep(1.1)
        nodes = dump_ui_nodes()
        tap_node(nodes, "地图")
        time.sleep(2.2)
        nodes = dump_ui_nodes()
        capture_screen(out_dir / "stress_10_waterfall_map.png")
        nav_node = assert_in_safe_bounds("WaterfallMap", nodes, "导航", h, 0, 0)
        back_node = assert_in_safe_bounds("WaterfallMap", nodes, "返回对话", h, 0, 0)
        if back_node["l"] < 40 or nav_node["r"] > w - 40:
            raise AssertionError(
                f"[WaterfallMap] Horizontal waterfall safe margin violated! "
                f"back.left={back_node['l']}, nav.right={nav_node['r']} (screenW={w})"
            )
        print(f"  [PASS] WaterfallMap | horizontal safe edges: left={back_node['l']}px, right={w - nav_node['r']}px")

        print("\nALL 10 HARSH MULTI-PROFILE CUTOUT + WATERFALL + 1.25x FONT BOUNDS ASSERTIONS PASSED 100%!")
        return 0
    finally:
        cleanup_device()


if __name__ == "__main__":
    sys.exit(main())
