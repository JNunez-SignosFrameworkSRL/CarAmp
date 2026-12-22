// Generates the FaIcons runtime + per-style data files: Compose ImageVectors from
// FontAwesome Pro SVGs, in 12 style families switchable at runtime (Settings > Appearance).
// Run with: node cli/icons/gen-faicons.mjs  (requires the FA Pro SVG library at the FA path below)
import { readFileSync, writeFileSync, mkdirSync } from "fs";
import { join } from "path";

const FA = "C:/Junior0310/Desarrollo/SignosFrameworkWeb/iconlib/FontAwesomePro_v7.1.0/svgs";
const OUT_DIR = "C:/Junior0310/CLAUDE_SCRIPTS/AndroidApps/caramp-project/caramp-source/app/src/main/java/com/junior0310/caramp/ui/icons";

// enumName, label, svg folder, folder used for icons flagged useSolid (filled-state icons)
const STYLES = [
    ["Thin", "Thin", "thin", "solid"],
    ["Light", "Light", "light", "solid"],
    ["Regular", "Regular", "regular", "solid"],
    ["Solid", "Solid", "solid", "solid"],
    ["SharpThin", "Sharp Thin", "sharp-thin", "sharp-solid"],
    ["SharpLight", "Sharp Light", "sharp-light", "sharp-solid"],
    ["SharpRegular", "Sharp Regular", "sharp-regular", "sharp-solid"],
    ["SharpSolid", "Sharp Solid", "sharp-solid", "sharp-solid"],
    ["DuotoneThin", "Duotone Thin", "duotone-thin", "duotone"],
    ["DuotoneLight", "Duotone Light", "duotone-light", "duotone"],
    ["DuotoneRegular", "Duotone Regular", "duotone-regular", "duotone"],
    ["Duotone", "Duotone", "duotone", "duotone"],
];

// prop: [faName, {mirror, useSolid}]
const MAP = {
    ArrowBack: ["arrow-left", { mirror: true }],
    Label: ["tag", { mirror: true }],
    PlaylistAdd: ["layer-plus", { mirror: true }],
    PlaylistPlay: ["list-music", { mirror: true }],
    QueueMusic: ["list-music", { mirror: true }],
    Sort: ["arrow-down-wide-short", { mirror: true }],
    VolumeMute: ["volume-slash", { mirror: true }],
    VolumeUp: ["volume-high", { mirror: true }],
    Wysiwyg: ["window", { mirror: true }],
    Article: ["file-lines", { mirror: true }],
    Save: ["floppy-disk"],
    AccountTree: ["folder-tree"],
    Add: ["plus"],
    Album: ["compact-disc"],
    ArrowCircleDown: ["circle-arrow-down"],
    ArrowCircleUp: ["circle-arrow-up"],
    ArrowDownward: ["arrow-down"],
    ArrowUpward: ["arrow-up"],
    Autorenew: ["arrows-rotate"],
    CenterFocusWeak: ["expand"],
    Check: ["check"],
    CheckCircle: ["circle-check"],
    ChevronRight: ["chevron-right"],
    ClearAll: ["broom-wide"],
    Close: ["xmark"],
    Colorize: ["eye-dropper"],
    ContentCut: ["scissors"],
    Dashboard: ["grid-2"],
    Delete: ["trash-can"],
    DeleteForever: ["trash-can-xmark"],
    Done: ["check"],
    Edit: ["pen"],
    ExpandMore: ["chevron-down"],
    Face: ["face-smile"],
    FastForward: ["forward"],
    FastRewind: ["backward"],
    // BigCar: favorites use the star everywhere (local songs and radio), not the heart.
    Favorite: ["star", { useSolid: true }], // filled star = favorited state
    FavoriteBorder: ["star"],
    FilterAlt: ["filter"],
    FindInPage: ["file-magnifying-glass"],
    // BigCar: download of YouTube / SoundCloud songs.
    Download: ["download"],
    FileAudio: ["file-audio"],
    FileVideo: ["file-video"],
    Folder: ["folder"],
    FolderCopy: ["folders"],
    FolderOpen: ["folder-open"],
    FolderPlus: ["folder-plus"],
    FormatSize: ["text-size"],
    Forward30: ["rotate-right"],
    GraphicEq: ["waveform-lines"],
    GridView: ["grid-2"],
    ListView: ["list", { mirror: true }],
    Group: ["user-group"],
    Headphones: ["headphones"],
    Headset: ["headset"],
    HeadsetOff: ["headphones-slash"],
    Home: ["house"],
    Icons: ["icons"],
    Image: ["image"],
    // BigCar: photos on a pending fix.
    Camera: ["camera"],
    ImportExport: ["arrow-down-arrow-up"],
    Info: ["circle-info"],
    KeyboardDoubleArrowLeft: ["angles-left"],
    KeyboardDoubleArrowRight: ["angles-right"],
    Language: ["globe"],
    LibraryMusic: ["album-collection"],
    ListTree: ["list-tree"],
    Lyrics: ["message-music"],
    MoreVert: ["ellipsis-vertical"],
    MotionPhotosPaused: ["circle-pause"],
    Movie: ["film"],
    MovieOff: ["film-slash"],
    MusicNote: ["music"],
    Palette: ["palette"],
    Pause: ["pause"],
    Person: ["user"],
    PlayArrow: ["play"],
    PlayCircle: ["circle-play"],
    CloudMusic: ["cloud-music"], // BigCar: SoundCloud source
    PriorityHigh: ["exclamation"],
    Radio: ["radio"],
    Recommend: ["thumbs-up"],
    Refresh: ["arrows-rotate"],
    Repeat: ["repeat"],
    RepeatOne: ["repeat-1"],
    RuleFolder: ["folder-gear"],
    Search: ["magnifying-glass"],
    Settings: ["gear"],
    Share: ["share-nodes"],
    Shuffle: ["shuffle"],
    SkipNext: ["forward-step"],
    SkipPrevious: ["backward-step"],
    SpaceBar: ["distribute-spacing-horizontal"],
    Star: ["star"],
    // BigCar: favorite stations use the star (outline = not saved, solid = saved); the
    // Suggested home tab moved from the star to sparkles so the star means only "favorite".
    StarFilled: ["star", { useSolid: true }],
    Sparkles: ["sparkles"],
    // BigCar: internet radio genre tiles and country picker.
    Trumpet: ["trumpet"],
    Guitar: ["guitar"],
    Drum: ["drum"],
    Speaker: ["speaker"],
    DrumSteelpan: ["drum-steelpan"],
    TreePalm: ["tree-palm"],
    Flower: ["flower"],
    Microphone: ["microphone"],
    GuitarElectric: ["guitar-electric"],
    Boombox: ["boombox"],
    Saxophone: ["saxophone"],
    Violin: ["violin"],
    RecordVinyl: ["record-vinyl"],
    Church: ["church"],
    Newspaper: ["newspaper"],
    EarthAmericas: ["earth-americas"],
    LocationDot: ["location-dot"],
    // BigCar: CarAmp keyboard (IME) special keys.
    KeyBackspace: ["delete-left"],
    // BigCar: the keyboard's "hide" key.
    KeyHide: ["keyboard-down"],
    KeyShift: ["up"],
    KeyShiftOn: ["up", { useSolid: true }],
    KeyCapsLock: ["up-to-line", { useSolid: true }],
    KeyEnter: ["turn-down-left"],
    KeySend: ["paper-plane"],
    KeyGo: ["arrow-right"],
    Keyboard: ["keyboard"],
    KeyHeight: ["arrows-up-down"],
    Vibrate: ["mobile-vibrate"],
    // BigCar: phone remote control of a CarAmp TV box.
    Tv: ["tv"],
    TvMusic: ["tv-music"],
    SendToTv: ["mobile-signal-out"],
    Wifi: ["wifi"],
    Unlink: ["link-slash"],
    Smartphone: ["mobile"],
    Sun: ["sun-bright"],
    Moon: ["moon"],
    Storage: ["database"],
    SupervisorAccount: ["users"],
    SwapHoriz: ["right-left"],
    TextFields: ["text"],
    TextFormat: ["font-case"],
    Tune: ["sliders"],
    Update: ["clock-rotate-left"],
    // BigCar: menu -> "Buscar actualizaciones" (the clock arrow above is the history).
    CheckUpdates: ["cloud-arrow-down"],
    Speed: ["gauge-high"],
    Timer: ["timer"],
    // BigCar: sources navigation, fullscreen video and Waze (A build).
    Sources: ["layer-group"],
    Bookmark: ["bookmark"],
    BookmarkAdded: ["bookmark", { useSolid: true }], // filled = saved state
    Navigation: ["location-arrow"],
    Fullscreen: ["expand"],
    FullscreenExit: ["compress"],
    AspectFit: ["arrows-left-right-to-line"],
    AspectFill: ["arrows-maximize"],
    OpenApp: ["arrow-up-right-from-square"],
    ExpandLess: ["chevron-up"],
};

function parseSvg(file) {
    const svg = readFileSync(file, "utf8");
    const vb = svg.match(/viewBox="0 0 (\d+) (\d+)"/);
    if (!vb) throw new Error(`no viewBox: ${file}`);
    if (Number(vb[2]) !== 512) throw new Error(`viewBox height ${vb[2]}: ${file}`);
    const paths = [];
    for (const tag of svg.matchAll(/<path\b[^>]*>/g)) {
        const d = tag[0].match(/ d="([^"]*)"/);
        if (!d || !d[1]) continue; // duotone primaries can be empty
        const op = tag[0].match(/ opacity="([^"]+)"/);
        paths.push({ d: d[1], alpha: op ? Number(op[1]) : 1 });
    }
    if (!paths.length) throw new Error(`no usable paths: ${file}`);
    return { vw: Number(vb[1]), paths };
}

const props = Object.keys(MAP);
mkdirSync(OUT_DIR, { recursive: true });

// per-style data files
let total = 0;
for (const [enumName, , folder, solidFolder] of STYLES) {
    const entries = props.map((prop) => {
        const [fa, opts = {}] = MAP[prop];
        const g = parseSvg(join(FA, opts.useSolid ? solidFolder : folder, fa + ".svg"));
        const paths = g.paths
            .map((p) => (p.alpha === 1 ? `FaPath("${p.d}")` : `FaPath("${p.d}", ${p.alpha}f)`))
            .join(", ");
        return `    "${prop}" to FaGlyph(${g.vw}f, arrayOf(${paths})),`;
    });
    const kt = `package com.junior0310.caramp.ui.icons

// Generated by cli/icons/gen-faicons.mjs from FontAwesome Pro 7.1.0 "${folder}" — do not edit by hand.
internal val faData${enumName}: Map<String, FaGlyph> = mapOf(
${entries.join("\n")}
)
`;
    writeFileSync(join(OUT_DIR, `FaIconsData${enumName}.kt`), kt, "utf8");
    total += kt.length;
}

// runtime
const mirrors = props.filter((p) => MAP[p][1]?.mirror);
const getters = props
    .map((p) => `    val ${p}: ImageVector get() = get("${p}")`)
    .join("\n");
const runtime = `package com.junior0310.caramp.ui.icons

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// Generated by cli/icons/gen-faicons.mjs — do not edit by hand.
// All in-app icons as FontAwesome Pro 7.1.0 ImageVectors, in ${STYLES.length} runtime-switchable
// style families. FaIcons.current is driven from Settings.iconStyle (wired in CoreTheme), and
// because every getter reads it as Compose state, changing the style live-recomposes all icons.

enum class FaStyle(val label: String) {
${STYLES.map(([n, l]) => `    ${n}("${l}"),`).join("\n")}
}

internal class FaPath(val d: String, val alpha: Float = 1f)
internal class FaGlyph(val vw: Float, val paths: Array<FaPath>)

object FaIcons {
    val current = mutableStateOf(FaStyle.Thin)

    private val data: Array<Map<String, FaGlyph>> = arrayOf(
${STYLES.map(([n]) => `        faData${n},`).join("\n")}
    )
    private val cache = Array(FaStyle.entries.size) { HashMap<String, ImageVector>() }
    private val mirrored = setOf(${mirrors.map((m) => `"${m}"`).join(", ")})

    /** Vector for an explicit style — used by the icon-style picker previews. */
    fun vector(style: FaStyle, name: String): ImageVector =
        cache[style.ordinal].getOrPut(name) {
            val glyph = data[style.ordinal][name] ?: error("Unknown FA icon: $name")
            val side = maxOf(glyph.vw, 512f)
            val b = ImageVector.Builder(
                name = "\${style.name}-$name",
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = side,
                viewportHeight = side,
                autoMirror = name in mirrored,
            )
            // centered in a square viewport so non-512-wide FA viewBoxes don't distort
            b.addGroup(name = "c", translationX = (side - glyph.vw) / 2f, translationY = (side - 512f) / 2f)
            for (p in glyph.paths) {
                b.addPath(pathData = addPathNodes(p.d), fill = SolidColor(Color.Black), fillAlpha = p.alpha)
            }
            b.clearGroup()
            b.build()
        }

    private fun get(name: String) = vector(current.value, name)

${getters}
}
`;
writeFileSync(join(OUT_DIR, "FaIcons.kt"), runtime, "utf8");
console.log(`wrote ${STYLES.length} data files + FaIcons.kt: ${props.length} icons, ${(total / 1024).toFixed(0)} KB data`);
