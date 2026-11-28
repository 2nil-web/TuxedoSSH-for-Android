'use strict';
/*
 * tuxssh.js : bibliothèque Node.js du protocole TuxedoSSH (voir PROTOCOL.md).
 * Node 14+, sans aucune dépendance (CommonJS).
 *
 * Un « élément » est un objet produit par text(), button()... (ou écrit à la main : tout objet JSON valide
 * convient). screen() assemble des éléments en une carte et l'envoie à l'application. Un bloc est un objet JSON
 * encadré par ESC ] 7770 ; <json> BEL ; tout ce qui est écrit hors blocs reste du texte de terminal (onglet « Brut »).
 */
const fs = require('fs');
const path = require('path');
const readline = require('readline');
const { execSync } = require('child_process');

const OSC = '\x1b]7770;';
const BEL = '\x07';
const ST = '\x1b\\';

/** Pause (secondes) utilisée par les démos pour les animations. */
const DELAY = parseFloat(process.env.SM_DELAY || '0.3');

// ---------------------------------------------------------------- envoi de blocs

/** Envoie un bloc JSON (terminateur BEL, ou ST = ESC \ avec st=true ; équivalents pour l'application).
 *  JSON.stringify échappe tous les caractères de contrôle : ni BEL ni ESC ne peuvent apparaître dans le bloc. */
function emit(obj, st = false) {
  process.stdout.write(OSC + JSON.stringify(obj) + (st ? ST : BEL));
}

/** Envoie une chaîne telle quelle comme contenu de bloc (pour tester un JSON invalide). */
function emitRaw(payload) {
  process.stdout.write(OSC + payload + BEL);
}

// ---------------------------------------------------------------- éléments

/** style : normal title subtitle muted error success warning code */
const text = (t, style = 'normal') => ({ type: 'text', text: t, style });
const divider = () => ({ type: 'divider' });
/** Les cellules peuvent être des chaînes, des nombres ou null (affiché vide).
 *  columns = null (ou tableau vide) : tableau sans ligne d'en-tête (la clé « columns » est omise). */
const table = (columns, rows) => (columns && columns.length ? { type: 'table', columns, rows } : { type: 'table', rows });
/** items : objet {clé: valeur}, ou tableau de [clé, valeur] / {k, v}. */
const kv = (items) => ({ type: 'kv', items });

/**
 * Icône lue dans un fichier .png ou .svg, au format attendu par le champ « icon » (URI data: en base64). Un SVG écrit
 * dans une chaîne (« <svg ... > ») peut aussi être passé tel quel à { icon }. Gardez les icônes petites (quelques Ko) :
 * elles voyagent dans le bloc JSON (1 Mo au plus pour tout le bloc, 200 000 caractères par icône).
 */
function iconFile(file) {
  const mime = { '.png': 'image/png', '.svg': 'image/svg+xml' }[path.extname(file).toLowerCase()];
  if (!mime) throw new Error('icône : seuls .png et .svg sont pris en charge');
  return `data:${mime};base64,${fs.readFileSync(file).toString('base64')}`;
}

/**
 * Bouton. style : primary secondary outline danger.
 *  - sans send : renvoie un événement « click » (à lire avec readEvent) ;
 *  - avec send : envoie ce texte (+ Entrée si newline) au shell, sans événement. À utiliser quand le script a
 *    rendu la main au shell : tant qu'il tourne, c'est lui qui reçoit ce texte sur son entrée.
 *  confirm : true (message par défaut) ou un message, demandé avant l'action.
 *  icon : image affichée avant le libellé (et dans la confirmation) : iconFile('x.png'), iconFile('x.svg') ou du SVG brut.
 */
function button(label, { id, send, newline = true, style = 'primary', confirm, icon } = {}) {
  const b = { type: 'button', label, style };
  if (id !== undefined) b.id = id;
  if (send !== undefined) { b.send = send; b.newline = newline; }
  if (confirm) b.confirm = confirm;
  if (icon) b.icon = icon;
  return b;
}

const input = (id, label = '', { default: def = '', placeholder = '', secret = false, numeric = false } = {}) =>
  ({ type: 'input', id, label, default: def, placeholder, secret, numeric });

/** options : tableau de chaînes, de {label, value} ou de couples [libellé, valeur]. */
const select = (id, options, { label = '', default: def = '' } = {}) => ({
  type: 'select', id, label, default: def,
  options: options.map((o) => (Array.isArray(o) ? { label: o[0], value: o[1] } : o)),
});

const checkbox = (id, label, def = false) => ({ type: 'checkbox', id, label, default: def });

/** value de 0 à 1, ou percent de 0 à 100 ; sans l'un ni l'autre : barre indéterminée. */
function progress(label = '', { value, percent, text: t = '' } = {}) {
  const p = { type: 'progress', label, text: t };
  if (value !== undefined) p.value = value;
  if (percent !== undefined) p.percent = percent;
  return p;
}

// ---------------------------------------------------------------- cartes (écrans)

/**
 * Affiche (ou remplace) la carte `id`. mode : replace | append | clear ; reset oublie les valeurs saisies.
 * icon : image affichée à gauche du titre (voir iconFile). Pour la retirer plus tard :
 * emit({ v: 1, id, icon: null, mode: 'append', widgets: [...] }).
 */
function screen(id, widgets, { title, mode = 'replace', reset = false, icon } = {}) {
  const b = { v: 1, id, mode, widgets };
  if (title !== undefined) b.title = title;
  if (icon !== undefined) b.icon = icon;
  if (reset) b.reset = true;
  emit(b);
}

/** Ajoute des éléments à la suite de la carte `id` (son titre est conservé). */
const append = (id, widgets) => emit({ v: 1, id, mode: 'append', widgets });

/** Supprime la carte `id` (et oublie ses valeurs saisies). */
const clear = (id) => emit({ v: 1, id, mode: 'clear' });

/**
 * Ordonne à l'application de sortir : 'session' (ferme la session et revient à la liste des connexions) ou 'app'
 * (ferme aussi l'application). À émettre en dernier : le script peut ensuite se terminer.
 */
function exitClient(target = 'session') {
  if (target !== 'session' && target !== 'app') throw new Error("exitClient : target doit valoir 'session' ou 'app'");
  emit({ v: 1, exit: target });
}

/** Bloc réduit à un seul élément (sans « widgets »), affiché dans la carte « main ».
 *  Réservé aux éléments sans « id » (text, divider, table, kv, progress). */
const bare = (widget) => emit(widget);

// ---------------------------------------------------------------- entrées

let rl = null;
let closed = false;
const queue = [];
const waiters = [];

function start() {
  if (rl) return;
  rl = readline.createInterface({ input: process.stdin, crlfDelay: Infinity });
  rl.on('line', (line) => {
    line = line.trim();
    if (!line.startsWith('{')) return; // lignes tapées au clavier dans l'onglet Brut : ignorées
    let ev;
    try { ev = JSON.parse(line); } catch (e) { return; }
    const w = waiters.shift();
    if (w) { clearTimeout(w.timer); w.resolve(ev); } else queue.push(ev);
  });
  rl.on('close', () => {
    closed = true;
    while (waiters.length) { const w = waiters.shift(); clearTimeout(w.timer); w.resolve(null); }
  });
}

/**
 * Lit la prochaine ligne JSON envoyée par l'application. Renvoie une promesse : l'événement (objet), ou null
 * si le délai (en secondes) expire ou si le flux est fermé (distinguez-les avec eof()).
 */
function readEvent(timeoutSeconds) {
  start();
  if (queue.length) return Promise.resolve(queue.shift());
  if (closed) return Promise.resolve(null);
  return new Promise((resolve) => {
    const w = { resolve, timer: null };
    if (timeoutSeconds !== undefined) {
      w.timer = setTimeout(() => {
        const i = waiters.indexOf(w);
        if (i >= 0) waiters.splice(i, 1);
        resolve(null);
      }, timeoutSeconds * 1000);
    }
    waiters.push(w);
  });
}

/** Vrai si l'application a fermé la session (fin du flux d'entrée). */
const eof = () => closed && queue.length === 0;

/** Vrai si l'application TuxedoSSH répond à un « ping » (hello) dans le délai (secondes). */
async function detect(timeoutSeconds = 2) {
  emit({ v: 1, ping: true });
  for (;;) {
    const ev = await readEvent(timeoutSeconds);
    if (ev === null) return false;
    if (ev.event === 'hello') return true;
  }
}

const sleep = (seconds = DELAY) => new Promise((r) => setTimeout(r, seconds * 1000));

/** Désactive l'écho du terminal pendant le dialogue (sinon les réponses JSON de l'application s'affichent dans
 *  l'onglet Brut). Renvoie une fonction qui rétablit l'état précédent. */
function noEcho() {
  let saved = null;
  try {
    saved = execSync('stty -g', { stdio: ['inherit', 'pipe', 'ignore'] }).toString().trim();
    execSync('stty -echo', { stdio: ['inherit', 'ignore', 'ignore'] });
  } catch (e) { saved = null; }
  return () => {
    if (saved) { try { execSync(`stty ${saved}`, { stdio: ['inherit', 'ignore', 'ignore'] }); } catch (e) { /* ignoré */ } }
  };
}

/** Ferme proprement l'entrée standard (permet à Node de se terminer). */
function close() {
  if (rl) rl.close();
  process.stdin.pause();
}

module.exports = {
  DELAY, emit, emitRaw, text, divider, table, kv, iconFile, exitClient, button, input, select, checkbox, progress,
  screen, append, clear, bare, readEvent, eof, detect, sleep, noEcho, close,
};
