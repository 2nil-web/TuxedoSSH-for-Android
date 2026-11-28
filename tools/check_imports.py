#!/usr/bin/env python3
"""check_imports.py : repère les identifiants Compose/AndroidX utilisés sans import (le code Android n'est pas compilable
hors d'Android Studio/Gradle). Heuristique : compare les noms utilisés à une liste de noms connus d'AndroidX/Compose."""
import re, sys, glob
KNOWN = """Canvas ExperimentalFoundationApi clickable combinedClickable horizontalScroll Arrangement Box Column PaddingValues Row Spacer
consumeWindowInsets fillMaxHeight fillMaxSize fillMaxWidth heightIn imePadding padding size width LazyColumn GridCells LazyVerticalGrid items
rememberScrollState KeyboardOptions verticalScroll AlertDialog Button Card DropdownMenu DropdownMenuItem ExperimentalMaterial3Api
FloatingActionButton HorizontalDivider IconButton MaterialTheme OutlinedButton OutlinedTextField RadioButton Scaffold Text TextButton
TopAppBar Composable getValue mutableStateOf remember setValue Alignment Modifier CornerRadius Offset Color StrokeCap FontWeight KeyboardType
PasswordVisualTransformation TextAlign TextOverflow Dp dp background Surface Tab TabRow PullToRefreshBox LaunchedEffect snapshotFlow
ImeAction sp BackHandler Switch rememberLazyListState KeyboardActions rememberLauncherForActivityResult ActivityResultContracts
rememberSaveable Bundle ComponentActivity setContent enableEdgeToEdge viewModels Toast LocalContext LocalDensity CircleShape RoundedCornerShape border Intent CreateDocument OpenDocument Checkbox ShortcutManagerCompat ShortcutInfoCompat IconCompat Bitmap Paint Typeface IconStyle stringResource StringRes RemoteIcon SVG ImageBitmap asImageBitmap BitmapFactory produceState Dispatchers withContext Image
AppCompatActivity AppCompatDelegate LocaleListCompat ClipData ClipboardManager Context Locale Uri Settings
SnackbarDuration SnackbarHost SnackbarHostState SnackbarResult rememberCoroutineScope launch""".split()
bad = 0
files = sorted(glob.glob("app/src/main/kotlin/org/tuxssh/**/*.kt", recursive=True))
sources = {f: open(f, encoding="utf-8").read() for f in files}

# Noms définis par le projet lui-même (fonctions composables, classes, constantes d'enum…), dans n'importe quel fichier.
declared = set()
for src in sources.values():
    declared |= set(re.findall(r"\b(?:fun|class|object|val|var)\s+(\w+)", src))
    for enum in re.findall(r"enum class \w+\s*\{([^}]*)\}", src, re.S):
        declared |= set(re.findall(r"\b(\w+)\b", enum.split("(")[0]))

for f in files:
    src = sources[f]
    imports = set()
    for m in re.finditer(r"^import ([\w.]+)(?: as (\w+))?$", src, re.M):
        imports.add(m.group(2) or m.group(1).split(".")[-1])
    body = re.sub(r"^import .*$", "", src, flags=re.M)
    body = re.sub(r'"(?:\\.|[^"\\])*"', '""', body)
    body = re.sub(r"/\*.*?\*/", "", body, flags=re.S)
    body = re.sub(r"(?m)//.*$", "", body)
    for name in KNOWN:
        if name in declared or name in imports:
            continue
        used = re.search(r"(?<![\w.])" + re.escape(name) + r"(?![\w])", body)
        # « background = … » est un argument nommé, pas l'extension Modifier.background.
        if name == "background" and re.search(r"\bbackground\s*=", body) and not re.search(r"\bbackground\s*\(", body):
            used = None
        if used:
            print(f"{f}: '{name}' utilisé sans import"); bad += 1
    # imports inutilisés
    for name in sorted(imports):
        # getValue/setValue servent aux propriétés déléguées (« by mutableStateOf »), sans apparaître dans le corps.
        if name in ("getValue", "setValue"):
            continue
        if not re.search(r"(?<![\w])" + re.escape(name) + r"(?![\w])", body):
            print(f"{f}: import inutilisé '{name}'")
print("anomalies :", bad); sys.exit(1 if bad else 0)
