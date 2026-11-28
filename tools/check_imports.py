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
rememberSaveable Bundle ComponentActivity setContent enableEdgeToEdge viewModels Toast LocalContext LocalDensity CircleShape RoundedCornerShape border Intent CreateDocument OpenDocument Checkbox ShortcutManagerCompat ShortcutInfoCompat IconCompat Bitmap Paint Typeface IconStyle stringResource StringRes RemoteIcon SVG ImageBitmap asImageBitmap BitmapFactory produceState Dispatchers withContext Image""".split()
bad = 0
for f in sorted(glob.glob("app/src/main/kotlin/org/sshmask/**/*.kt", recursive=True)):
    src = open(f, encoding="utf-8").read()
    imports = set()
    for m in re.finditer(r"^import ([\w.]+)(?: as (\w+))?$", src, re.M):
        imports.add(m.group(2) or m.group(1).split(".")[-1])
    body = re.sub(r"^import .*$", "", src, flags=re.M)
    body = re.sub(r'"(?:\\.|[^"\\])*"', '""', body)
    body = re.sub(r"/\*.*?\*/", "", body, flags=re.S)
    body = re.sub(r"(?m)//.*$", "", body)
    for name in KNOWN:
        if re.search(r"(?<![\w.])" + re.escape(name) + r"(?![\w])", body) and name not in imports:
            # défini localement ?
            if re.search(r"(fun|class|object|val)\s+" + re.escape(name) + r"\b", body): continue
            print(f"{f}: '{name}' utilisé sans import"); bad += 1
    # imports inutilisés
    for name in sorted(imports):
        if not re.search(r"(?<![\w])" + re.escape(name) + r"(?![\w])", body):
            print(f"{f}: import inutilisé '{name}'")
print("anomalies :", bad); sys.exit(1 if bad else 0)
