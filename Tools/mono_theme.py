#!/usr/bin/env python3
"""Build Humogram's two default themes - the colours of Telegram for iPhone -
into assets/mono.attheme (day) and assets/monodark.attheme (night).

    python Tools/mono_theme.py            # rewrites both asset files
    python Tools/mono_theme.py --check    # only run the contrast checks
    python Tools/mono_theme.py --pad N    # pad both files to N bytes (see below)

History: these began (2026-11-24) as black-and-white "Mono" themes; the same
day the owner asked for the colours of Telegram on his iPhone instead. The file
and asset names stayed, so nothing that loads them had to move. The theme keys
("Mono", "Mono Dark" - Theme.MONO_LIGHT / MONO_DARK) are internal names only.

Why a script and not two hand-written files: a theme is ~770 colour keys, and
upstream adds more at every rebase. So the themes are derived: start from the
colours Telegram already ships for a light and a dark UI, recolour them by rule
into the iOS palette below, then state by hand the few dozen values that are
design. Rules, in order, for each key:

  1. KEEP      a colour that carries meaning stays: red for errors and delete,
               the green/red of a quiz, syntax colours, chart lines, Premium,
               the group-call screen, the colourful placeholder avatars and
               name colours, the story rings.
  2. ON-ACCENT text/icons drawn ON an accent fill: white (the accent is a
               mid blue in both themes).
  3. ACCENT    any other saturated colour was Telegram's blue: it becomes the
               iOS accent of the theme.
  4. NEUTRAL   everything else becomes a pure grey of the same brightness,
               pushed through a tone curve so the night theme's base is true
               black, as on an iPhone.
  5. OVERRIDES the surfaces, texts and bubbles of iOS, measured from the
               owner's own iPhone screenshots (2026-11-24).

Outgoing bubbles are accent-coloured in both themes with white text, so their
keys are built from the night palette's *incoming* twins and mapped onto a
coloured surface: accent -> white, greys -> white at the matching opacity.

--pad exists for trying colours on a device without rebuilding the APK.
Theme.getAssetFile() re-copies the asset whenever sizes differ, so a file pushed
with `run-as ... cp` survives only if it is as long as the packaged one. Build
once with padded files, then push new padded files of the same length. Ship
unpadded.
"""

import argparse
import colorsys
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
MAIN = os.path.join(HERE, "..", "TMessagesProj", "src", "main")
ACTION_BAR = os.path.join(MAIN, "java", "org", "telegram", "ui", "ActionBar")
ASSETS = os.path.join(MAIN, "assets")

CONSTANTS = {
    "TELEGRAM_COLOR": 0xFF229AF0,
    "TELEGRAM_COLOR_TEXT": 0xFF298ACF,
    "DEFAULT_BLACK_TEXT": 0xFF1A1D21,
    "Color.WHITE": 0xFFFFFFFF,
}

WHITE = 0xFFFFFFFF
BLACK = 0xFF000000

# The accent of each theme. Night: the cyan-blue on the owner's iPhone,
# measured from its unread badge and selected tab. Day: iOS's own blue.
ACCENT = {False: 0xFF007AFF, True: 0xFF41BCEB}
# Outgoing bubbles. Night: the accent the way Telegram for iOS derives a night
# bubble from it (hue x1.019, saturation x0.731, brightness x0.59). Day: a
# slightly lighter blue than the accent, with white text.
OUT_BUBBLE = {False: 0xFF2B88F5, True: 0xFF41728A}
OUT_BUBBLE_SELECTED = {False: 0xFF1F78DF, True: 0xFF4E8299}


# --------------------------------------------------------------------------
# Reading upstream

def _u32(v):
    return v & 0xFFFFFFFF


def _expr(text):
    text = text.split("//")[0].strip()
    if text in CONSTANTS:
        return CONSTANTS[text]
    m = re.fullmatch(r"ColorUtils\.setAlphaComponent\(Color\.WHITE, (\d+)\)", text)
    if m:
        return (int(m.group(1)) << 24) | 0xFFFFFF
    if text.lower().startswith("0x"):
        return _u32(int(text, 16))
    return _u32(int(text))


def load_upstream():
    """(defaults, fallback, known): keyed by the key's string name."""
    src = open(os.path.join(ACTION_BAR, "ThemeColors.java"), encoding="utf-8").read()
    names = dict(re.findall(r'colorKeysMap\.put\((key_\w+),\s*"([^"]+)"\)', src))
    defaults = {}
    for key, expr in re.findall(r"defaultColors\[(key_\w+)\]\s*=\s*([^;]+);", src):
        if key in names:
            defaults[names[key]] = _expr(expr)
    theme = open(os.path.join(ACTION_BAR, "Theme.java"), encoding="utf-8").read()
    fallback = {}
    for key, to in re.findall(r"fallbackKeys\.put\((?:Theme\.)?(key_\w+),\s*(?:Theme\.)?(key_\w+)\)", theme):
        if key in names and to in names:
            fallback[names[key]] = names[to]
    return defaults, fallback, set(names.values())


def load_theme(asset):
    out = {}
    with open(os.path.join(ASSETS, asset), encoding="utf-8", errors="replace") as f:
        for line in f:
            line = line.rstrip("\r\n")
            if line.startswith("WPS"):
                break
            if "=" not in line:
                continue
            key, value = line.split("=", 1)
            try:
                out[key] = _u32(int(value[1:], 16)) if value.startswith("#") else _u32(int(value))
            except ValueError:
                pass
    return out


def resolve(theme, defaults, fallback):
    """The colour each key has when `theme` is applied - the lookup
    Theme.getColor() does: the file, then the fallback key, then the defaults."""
    out = {}
    for name in set(defaults) | set(theme):
        if name in theme:
            out[name] = theme[name]
        elif fallback.get(name) in theme:
            out[name] = theme[fallback[name]]
        elif name in defaults:
            out[name] = defaults[name]
    return out


# --------------------------------------------------------------------------
# Colour maths

def rgb(c):
    return (c >> 16) & 255, (c >> 8) & 255, c & 255


def alpha(c):
    return (c >> 24) & 255


def with_alpha(c, a):
    return ((max(0, min(255, int(a))) & 255) << 24) | (c & 0xFFFFFF)


def grey(level, a=255):
    level = max(0, min(255, int(round(level))))
    return (a << 24) | (level << 16) | (level << 8) | level


def luma(c):
    r, g, b = rgb(c)
    return 0.299 * r + 0.587 * g + 0.114 * b


def hsv(c):
    r, g, b = rgb(c)
    return colorsys.rgb_to_hsv(r / 255.0, g / 255.0, b / 255.0)


def is_red(c):
    h, s, v = hsv(c)
    h *= 360
    return s >= 0.40 and v >= 0.45 and (h < 18 or h >= 342)


def rel_luminance(c):
    def lin(u):
        u /= 255.0
        return u / 12.92 if u <= 0.03928 else ((u + 0.055) / 1.055) ** 2.4
    r, g, b = rgb(c)
    return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)


def over(fg, bg):
    a = alpha(fg) / 255.0
    return (0xFF << 24) | sum(
        int(round(f * a + b * (1 - a))) << shift
        for f, b, shift in zip(rgb(fg), rgb(bg), (16, 8, 0)))


def contrast(fg, bg):
    a, b = rel_luminance(over(fg, bg)), rel_luminance(bg)
    hi, lo = max(a, b), min(a, b)
    return (hi + 0.05) / (lo + 0.05)


# --------------------------------------------------------------------------
# 1. KEEP

KEEP_PREFIXES = (
    "voipgroup_",              # group calls: one dark design in every theme
    "premium",                 # Premium's own gradients
    "starsGradient",
    "statisticChartLine_",     # lines of a chart must stay tellable apart
    "code_",                   # syntax highlighting is content
    "color_",                  # the generic palette our own status rows use
    "stories_circle",          # the story rings: green-blue, as on iOS
    "reactionStar",
    "avatar_background",       # colourful placeholder avatars, as on iOS
    "avatar_nameInMessage",    # the colours of names in groups
    "calls_callReceived",      # green/red call arrows
)

KEEP_NAMES = {
    "windowBackgroundWhiteGreenText", "windowBackgroundWhiteGreenText2",
    "chat_inPollCorrectAnswer", "chat_outPollCorrectAnswer",
    "botKeyboard_button_success",
    "chat_BlurAlpha", "chat_BlurAlphaSlow",
    "chat_attachLocationBackground", "chat_attachContactBackground",
    "chat_attachPollBackground", "chat_attachAudioBackground",
    "chat_attachGalleryBackground", "chat_attachFileBackground",
}

# Red that is decoration rather than a warning.
NOT_SEMANTIC_RED = ("switch2Track", "chats_menuTopBackground", "chats_archivePullDown")

OMIT = {
    "chat_outBubbleGradient", "chat_outBubbleGradient2", "chat_outBubbleGradient3",
    "chat_outBubbleGradientAnimated", "chat_outBubbleGradientSelectedOverlay",
    "chat_wallpaper_gradient_to", "key_chat_wallpaper_gradient_to2",
    "key_chat_wallpaper_gradient_to3", "chat_wallpaper_gradient_rotation",
    "chat_inBubbleSelectedOverlay", "chat_outBubbleSelectedOverlay",
    "wallpaperFileOffset",
}


def kept(name, colour):
    if name in KEEP_NAMES or name.startswith(KEEP_PREFIXES):
        return True
    if is_red(colour) and not name.startswith(NOT_SEMANTIC_RED):
        return True
    return False


# --------------------------------------------------------------------------
# 2. ON-ACCENT - drawn on an accent fill

ON_ACCENT = {
    "chat_attachCheckBoxCheck", "chat_attachIcon", "chat_goDownButtonCounter",
    "chat_inContactIcon", "chat_inMediaIcon", "chat_inMediaIconSelected",
    "chat_inFileProgress", "chat_inFileProgressSelected",
    "chat_inAudioProgress", "chat_inAudioSelectedProgress",
    "chat_inReactionButtonTextSelected",
    "chat_messagePanelVoicePressed", "chat_messagePanelVoiceDuration",
    "chat_recordedVoicePlayPause", "chat_recordedVoiceProgressInner",
    "chats_actionIcon", "chats_archiveIcon", "chats_archiveText",
    "chats_mentionIcon", "chats_unreadCounterText", "chats_verifiedCheck",
    "profile_verifiedCheck", "profile_actionIcon",
    "checkboxCheck", "checkboxSquareCheck", "dialogCheckboxSquareCheck",
    "dialogRoundCheckBoxCheck", "contacts_inviteText", "dialogFloatingIcon",
    "fastScrollText", "featuredStickers_buttonText",
    "featuredStickers_buttonProgress", "files_folderIcon",
    "location_sendLocationIcon", "location_sendLiveLocationIcon",
    "location_actionIcon", "passport_authorizeText", "picker_badgeText",
    "chat_emojiPanelBadgeText", "chats_tabUnreadActiveText",
    "chat_unreadMessagesStartText", "topics_unreadCounterText",
    "chat_editMediaButtonIcon", "chat_messagePanelSendIcon",
    "windowBackgroundCheckText", "returnToCallText",
}

# Text on a surface that is dark in both themes (the toast, the tooltip).
ALWAYS_LIGHT = {"undo_infoColor", "chat_gifSaveHintText"}


# --------------------------------------------------------------------------
# 3 + 4. The generic mapping

def tone_light(level):
    """Day: Telegram's text is a soft blue-black (#1A1D21); iOS's is black."""
    if level < 0x40:
        return level * (0x00 / float(0x40)) if level < 0x28 else (level - 0x28) * (0x40 / float(0x18))
    return level


def tone_dark(level):
    """Night: Telegram's base surface is #181819; iOS's is black."""
    if level <= 0x18:
        return 0
    if level < 0x60:
        return (level - 0x18) * (0x60 / float(0x60 - 0x18))
    return level


def generic(name, colour, dark):
    a = alpha(colour)
    if kept(name, colour):
        return colour
    if name in ALWAYS_LIGHT or name in ON_ACCENT:
        return with_alpha(WHITE, a)
    h, s, v = hsv(colour)
    if s >= 0.40 and v >= (0.45 if dark else 0.30):
        return with_alpha(ACCENT[dark], a)
    return grey(tone_dark(luma(colour)) if dark else tone_light(luma(colour)), a)


def on_bubble(name, colour, dark):
    """A key of the outgoing bubble, which is accent-coloured in both themes:
    what was accent becomes white, what sat on an accent fill takes the
    bubble's colour, and greys become white at the matching opacity - so
    small print is a translucent white whatever the bubble's hue."""
    a = alpha(colour)
    if kept(name, colour):
        return colour
    if name in ON_ACCENT:
        return with_alpha(OUT_BUBBLE[dark], a)
    h, s, v = hsv(colour)
    if s >= 0.40 and v >= 0.45:
        return with_alpha(WHITE, a)
    return with_alpha(WHITE, a * luma(colour) / 255.0)


# --------------------------------------------------------------------------
# Outgoing bubbles

OUT_TO_IN = {
    "chat_messageTextOut": "chat_messageTextIn",
    "chat_messageLinkOut": "chat_messageLinkIn",
    "chat_outLinkSelectBackground": "chat_linkSelectBackground",
    "chat_outTextSelectionHighlight": "chat_inTextSelectionHighlight",
    "chat_outTextSelectionCursor": "chat_TextSelectionCursor",
    "chat_outAdminText": "chat_adminText",
    "chat_outAdminSelectedText": "chat_adminSelectedText",
    "chat_outUpCall": "chat_inDownCall",
    "chat_outReplyLine2": "chat_inReplyLine",
    "chat_outAudioPerformerText": "chat_inAudioPerfomerText",
    "chat_outAudioPerformerSelectedText": "chat_inAudioPerfomerSelectedText",
}

OUT_INK = {
    "chat_outSentCheck", "chat_outSentCheckSelected", "chat_outSentCheckRead",
    "chat_outSentCheckReadSelected",
}


def is_out(name):
    return name.startswith("chat_out") or name in OUT_TO_IN


def in_twin(name):
    if name in OUT_TO_IN:
        return OUT_TO_IN[name]
    return "chat_in" + name[len("chat_out"):]


# --------------------------------------------------------------------------
# 5. OVERRIDES - iOS

def common(dark):
    accent = ACCENT[dark]
    o = {
        "telegram_color_dialogsLogo": WHITE if dark else BLACK,
        "chat_messageTextOut": WHITE,
        "chat_messageLinkOut": WHITE,
        "chat_outTextSelectionCursor": WHITE,
        "chat_outTextSelectionHighlight": 0x52FFFFFF,
        "chat_outLinkSelectBackground": 0x3DFFFFFF,
        "chat_outBubble": OUT_BUBBLE[dark],
        "chat_outBubbleSelected": OUT_BUBBLE_SELECTED[dark],
        "chat_outBubbleShadow": 0x00000000,
        "chat_inBubbleShadow": 0x00000000,
        "chat_outCodeBackground": 0x24FFFFFF,
        "chat_outBubbleLocationPlaceholder": 0x24FFFFFF,
        "chat_outFileBackground": 0x26FFFFFF,
        "chat_outFileBackgroundSelected": 0x33FFFFFF,
        "chat_outLocationBackground": 0x26FFFFFF,
        "chat_outLoader": WHITE,
        "chat_outLoaderSelected": WHITE,
        "chat_outMediaIcon": OUT_BUBBLE[dark],
        "chat_outMediaIconSelected": OUT_BUBBLE_SELECTED[dark],
        "chat_outContactBackground": WHITE,
        "chat_outContactIcon": OUT_BUBBLE[dark],
        "chat_outReactionButtonBackground": WHITE,
        "chat_outReactionButtonText": WHITE,
        "chat_outReactionButtonTextSelected": OUT_BUBBLE[dark],
        # small print on the coloured bubble: white at 70%, as iOS draws it
        "chat_outTimeText": 0xB3FFFFFF,
        "chat_outTimeSelectedText": 0xB3FFFFFF,
        "chat_outViews": 0xB3FFFFFF,
        "chat_outViewsSelected": 0xB3FFFFFF,
        "chat_outSentClock": 0xB3FFFFFF,
        "chat_outSentClockSelected": 0xB3FFFFFF,
        # switches are green on iOS
        "switchTrackChecked": 0xFF30D158 if dark else 0xFF34C759,
        "switch2TrackChecked": 0xFF30D158 if dark else 0xFF34C759,
        "switchTrack": 0xFF39393D if dark else 0xFFE9E9EB,
        "switch2Track": 0xFF39393D if dark else 0xFFE9E9EB,
        # the header toggle rows ("Enable ...")
        "windowBackgroundChecked": accent,
        "windowBackgroundUnchecked": 0xFF39393D if dark else 0xFF8E8E93,
        "windowBackgroundCheckText": WHITE,
        "switchTrackBlue": 0x66FFFFFF,
        "switchTrackBlueChecked": WHITE,
        "switchTrackBlueThumb": 0xFF39393D if dark else 0xFF8E8E93,
        "switchTrackBlueThumbChecked": accent,
        "switchTrackBlueSelector": 0x1FFFFFFF,
        "switchTrackBlueSelectorChecked": 0x1FFFFFFF,
        # iOS's red
        "fill_RedNormal": 0xFFFF453A if dark else 0xFFFF3B30,
        "text_RedRegular": 0xFFFF453A if dark else 0xFFFF3B30,
        "text_RedBold": 0xFFFF453A if dark else 0xFFFF3B30,
        "chats_draft": 0xFFFF453A if dark else 0xFFFF3B30,
        # the toast stays dark, as upstream; its action is the accent
        "undo_background": 0xF2262628 if dark else 0xF21C1C1E,
        "undo_cancelColor": ACCENT[True],
        "chat_gifSaveHintBackground": 0xF2262628 if dark else 0xF21C1C1E,
        # links and accent texts
        "windowBackgroundWhiteLinkText": accent,
        "windowBackgroundWhiteBlueText4": accent,
        "chats_unreadCounter": accent,
        "chats_unreadCounterText": WHITE,
        "chats_sentReadCheck": accent,
        "chats_sentCheck": accent,
        "chats_actionBackground": accent,
        "featuredStickers_addButton": accent,
        "chat_messagePanelSend": accent,
        "chat_messagePanelVoiceBackground": accent,
    }
    return o


def overrides_light():
    ink, ink2, sep = BLACK, 0xFF8E8E93, 0xFFC8C7CC
    o = common(False)
    o.update({
        "windowBackgroundWhite": WHITE,
        "windowBackgroundGray": 0xFFEFEFF4,
        "graySection": 0xFFEFEFF4,
        "dialogBackground": WHITE,
        "dialogBackgroundGray": 0xFFEFEFF4,
        "actionBarDefault": WHITE,
        "actionBarDefaultArchived": WHITE,
        "chats_menuBackground": WHITE,
        "divider": sep,
        "windowBackgroundWhiteBlackText": ink,
        "windowBackgroundWhiteGrayText": ink2,
        "windowBackgroundWhiteGrayText2": ink2,
        "windowBackgroundWhiteGrayText3": ink2,
        "windowBackgroundWhiteGrayText4": ink2,
        "windowBackgroundWhiteHintText": 0xFFC4C4C6,
        "key_graySectionText": 0xFF6D6D72,
        "chats_name": ink,
        "chats_message": ink2,
        "chats_date": ink2,
        "chats_pinnedOverlay": 0xFFF7F7F7,
        "chats_unreadCounterMuted": 0xFFB6B6BB,
        "actionBarDefaultTitle": ink,
        "actionBarDefaultIcon": ink,
        "chat_emojiPanelBackground": 0xFFF7F7F7,
        "chat_messagePanelBackground": 0xFFF7F7F7,
        "chat_topPanelBackground": 0xFFF7F7F7,
        "chat_wallpaper": WHITE,
        "chat_inBubble": 0xFFEDEDF0,
        "chat_inBubbleSelected": 0xFFDCDCE0,
        "chat_messageTextIn": ink,
        "chat_messageLinkIn": ACCENT[False],
        "chat_inTimeText": ink2,
        "chat_selectedBackground": 0x14007AFF,
        "chat_serviceBackground": 0xFFE9E9EE,
        "chat_serviceBackgroundSelected": 0xFFDCDCE0,
        "chat_serviceText": 0xFF6D6D72,
        "chat_serviceLink": ACCENT[False],
        "chat_serviceIcon": 0xFF6D6D72,
        "chat_inCodeBackground": 0x14000000,
        "chat_inBubbleLocationPlaceholder": 0x14000000,
        "chat_linkSelectBackground": 0x24007AFF,
        "chat_inTextSelectionHighlight": 0x38007AFF,
        "chat_textSelectBackground": 0x38007AFF,
        "chat_TextSelectionCursor": ACCENT[False],
        "glass_targetMainTabs": WHITE,
        "glass_targetMainTopPanel": WHITE,
    })
    return o


def overrides_dark():
    ink, ink2, sep, card = WHITE, 0xFF8E8E93, 0xFF2C2C2E, 0xFF1C1C1E
    o = common(True)
    o.update({
        # black lists and pages, #1C1C1E cards and sheets, as on an iPhone
        "windowBackgroundWhite": BLACK,
        "windowBackgroundGray": BLACK,
        "graySection": BLACK,
        "dialogBackground": card,
        "dialogBackgroundGray": 0xFF2C2C2E,
        "actionBarDefault": BLACK,
        "actionBarDefaultArchived": BLACK,
        "actionBarActionModeDefault": BLACK,
        "actionBarActionModeDefaultTop": BLACK,
        "actionBarDefaultSubmenuBackground": 0xFF252527,
        "actionBarDefaultSubmenuSeparator": card,
        "chats_menuBackground": card,
        "divider": sep,
        "windowBackgroundWhiteBlackText": ink,
        "windowBackgroundWhiteGrayText": ink2,
        "windowBackgroundWhiteGrayText2": ink2,
        "windowBackgroundWhiteGrayText3": ink2,
        "windowBackgroundWhiteGrayText4": ink2,
        "windowBackgroundWhiteHintText": 0xFF5A5A5E,
        "windowBackgroundWhiteGrayIcon": 0xFFE5E5EA,
        "dialogIcon": 0xFFE5E5EA,
        "key_graySectionText": ink2,
        "chats_name": ink,
        "chats_message": ink2,
        "chats_date": ink2,
        "chats_pinnedOverlay": card,
        "chats_unreadCounterMuted": 0xFF48484A,
        "actionBarDefaultTitle": ink,
        "actionBarDefaultIcon": ink,
        "chat_emojiPanelBackground": card,
        "chat_messagePanelBackground": BLACK,
        "chat_topPanelBackground": card,
        "glass_targetMainTabs": card,
        "glass_targetMainTopPanel": card,
        "chat_goDownButton": card,
        "groupcreate_spanBackground": 0xFF2C2C2E,
        "dialogSearchBackground": card,
        "chat_wallpaper": BLACK,
        "chat_inBubble": 0xFF262628,
        "chat_inBubbleSelected": 0xFF3A3A3C,
        "chat_messageTextIn": ink,
        "chat_messageLinkIn": ACCENT[True],
        "chat_inTimeText": ink2,
        "chat_selectedBackground": 0x2641BCEB,
        "chat_serviceBackground": 0xFF262628,
        "chat_serviceBackgroundSelected": 0xFF3A3A3C,
        "chat_serviceText": 0xFFE5E5EA,
        "chat_serviceLink": ACCENT[True],
        "chat_serviceIcon": 0xFFE5E5EA,
        "chat_inFileBackground": 0xFF3A3A3C,
        "chat_inFileBackgroundSelected": 0xFF48484A,
        "chat_inLocationBackground": 0xFF3A3A3C,
        "chat_inLoaderPhoto": 0xFF3A3A3C,
        "chat_inCodeBackground": 0x24FFFFFF,
        "chat_inBubbleLocationPlaceholder": 0x24FFFFFF,
        "chat_linkSelectBackground": 0x4041BCEB,
        "chat_inTextSelectionHighlight": 0x5241BCEB,
        "chat_textSelectBackground": 0x5241BCEB,
        "chat_TextSelectionCursor": ACCENT[True],
        "avatar_backgroundInProfileBlue": card,
        "avatar_backgroundActionBarBlue": BLACK,
    })
    return o


# --------------------------------------------------------------------------
# Assembly

def build(dark, defaults, fallback, known):
    day = resolve(load_theme("day.attheme"), defaults, fallback)
    night = resolve(load_theme("night.attheme"), defaults, fallback)
    source = night if dark else day

    out = {}
    for name, colour in source.items():
        if name in OMIT or name not in known or is_out(name):
            continue
        out[name] = generic(name, colour, dark)

    for name in sorted(n for n in known if is_out(n)):
        if name in OMIT:
            continue
        if name in OUT_INK:
            out[name] = WHITE
            continue
        twin = in_twin(name)
        colour = night.get(twin)
        if colour is None:
            colour = source.get(name)
            if colour is None:
                continue
            out[name] = on_bubble(name, colour, dark)
            continue
        if source.get(name) is not None and kept(name, source[name]):
            out[name] = source[name]
            continue
        out[name] = on_bubble(twin, colour, dark)

    out.update(overrides_dark() if dark else overrides_light())
    for name in OMIT:
        out.pop(name, None)
    return out


CHECKS = [
    ("windowBackgroundWhiteBlackText", "windowBackgroundWhite", 7.0),
    ("windowBackgroundWhiteGrayText2", "windowBackgroundWhite", 3.0),
    ("chats_name", "windowBackgroundWhite", 7.0),
    ("chats_message", "windowBackgroundWhite", 3.0),
    ("chats_unreadCounterText", "chats_unreadCounter", 2.0),  # white on iOS's cyan, as on the phone
    ("actionBarDefaultTitle", "actionBarDefault", 7.0),
    ("chat_messageTextIn", "chat_inBubble", 7.0),
    ("chat_messageTextOut", "chat_outBubble", 3.0),
    ("chat_inTimeText", "chat_inBubble", 2.6),
    ("chat_outTimeText", "chat_outBubble", 2.0),
    ("chat_serviceText", "chat_serviceBackground", 4.0),
    ("featuredStickers_buttonText", "featuredStickers_addButton", 2.0),
    ("dialogTextBlack", "dialogBackground", 7.0),
    ("windowBackgroundWhiteBlueText4", "windowBackgroundWhite", 2.4),
    ("undo_infoColor", "undo_background", 7.0),
]


def check(label, colours):
    ok = True
    for fg, bg, need in CHECKS:
        if fg not in colours or bg not in colours:
            print("  %s: missing %s or %s" % (label, fg, bg))
            ok = False
            continue
        base = colours[bg]
        if alpha(base) != 255:
            base = over(base, colours["windowBackgroundWhite"])
        ratio = contrast(colours[fg], base)
        if ratio < need:
            print("  %s: %s on %s is %.1f:1, wants %.1f:1" % (label, fg, bg, ratio, need))
            ok = False
    return ok


def write(asset, colours, pad):
    lines = ["%s=#%08X" % (name, colours[name]) for name in sorted(colours)]
    data = ("\n".join(lines) + "\n").encode("ascii")
    if pad:
        if len(data) > pad:
            sys.exit("%s is %d bytes, more than --pad %d" % (asset, len(data), pad))
        data += b"\n" * (pad - len(data))
    with open(os.path.join(ASSETS, asset), "wb") as f:
        f.write(data)
    return len(data)


def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--check", action="store_true", help="run the contrast checks, write nothing")
    ap.add_argument("--pad", type=int, default=0, help="pad each file to this many bytes")
    args = ap.parse_args()

    defaults, fallback, known = load_upstream()
    good = True
    for asset, dark in (("mono.attheme", False), ("monodark.attheme", True)):
        colours = build(dark, defaults, fallback, known)
        good &= check(asset, colours)
        if not args.check:
            size = write(asset, colours, args.pad)
            print("%s: %d keys, %d bytes" % (asset, len(colours), size))
    if not good:
        sys.exit(1)


if __name__ == "__main__":
    main()
