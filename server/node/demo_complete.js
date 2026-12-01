#!/usr/bin/env node
'use strict';
/*
 * demo_complete.js : démonstration de TOUS les cas du protocole TuxedoSSH, en Node.js.
 * À lancer dans une session ouverte depuis l'application TuxedoSSH :   node demo_complete.js
 * (ou comme « Commande à lancer » de la connexion : node ~/tuxssh/demo_complete.js)
 *
 * Pages :  Éléments · Formulaire · Modes d'écran · Progression · Cas limites · Protocole v1 · Icônes · Boutons « send »
 */
const path = require('path');
const sm = require('./tuxssh');

const ICONS = path.join(__dirname, '..', 'icons');
// SVG écrit directement dans le script : une chaîne « <svg ... > » est acceptée telle quelle
const SVG_RAW = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><circle cx="12" cy="12" r="10" fill="#E53935"/><path d="M7 12h10" stroke="#fff" stroke-width="3" stroke-linecap="round"/></svg>';

const LANG_NAME = 'node';
let logCount = 0;

// ---------------------------------------------------------------- pages

function menu() {
  sm.screen('menu', [
    sm.text('Chaque bouton ouvre une carte qui illustre une partie du protocole.', 'muted'),
    sm.kv({ Protocole: '1', Langage: LANG_NAME, Spécification: 'PROTOCOL.md' }),
    sm.divider(),
    sm.button('Éléments', { id: 'widgets', style: 'secondary' }),
    sm.button('Formulaire', { id: 'form', style: 'secondary' }),
    sm.button("Modes d'écran", { id: 'log', style: 'secondary' }),
    sm.button('Progression', { id: 'progress', style: 'secondary' }),
    sm.button('Cas limites', { id: 'limits', style: 'secondary' }),
    sm.button('Protocole v1 (layout, tuxjson)', { id: 'v1', style: 'secondary' }),
    sm.button('Icônes PNG / SVG', { id: 'icons', style: 'secondary' }),
    sm.button('Boutons send', { id: 'send', style: 'outline' }),
    sm.button('Quitter la session (exit)', { id: 'exit_session', style: 'outline', confirm: 'Fermer la session depuis le serveur ?' }),
    sm.button("Quitter l'application (exit app)", { id: 'exit_app', style: 'outline', confirm: "Fermer toute l'application depuis le serveur ?" }),
    sm.button('Quitter', { id: 'quit', style: 'danger', confirm: 'Quitter la démonstration ?' }),
  ], { title: `TuxedoSSH : démonstration complète (${LANG_NAME})` });
}

function pageWidgets() {
  sm.screen('widgets', [
    sm.text('text : normal', 'normal'),
    sm.text('text : title', 'title'),
    sm.text('text : subtitle', 'subtitle'),
    sm.text('text : muted', 'muted'),
    sm.text('text : error', 'error'),
    sm.text('text : success', 'success'),
    sm.text('text : warning', 'warning'),
    sm.text('text : code (ls -l /etc | head)', 'code'),
    { type: 'text', text: 'text : champ inconnu ignoré', style: 'muted', futur: true },
    sm.divider(),
    sm.table(['Disque', 'Taille', 'Utilisé'], [['sda', '1T', 40], ['sdb', '500G', null], ['sdc', 2.5, 7]]),
    sm.table(null, [['table sans colonnes', 'ok'], ['autre ligne', 'ok']]),
    sm.kv({ Noyau: '6.18', Charge: 0.4 }),
    sm.kv([['Forme liste', 'paires [k,v]'], { k: 'Forme objet', v: '{k,v}' }]),
    sm.progress('progress : value 0..1', { value: 0.4, text: '40 %' }),
    sm.progress('progress : percent', { percent: 75, text: '75 %' }),
    sm.progress('progress : indéterminé'),
    { type: 'hologramme', note: 'élément inconnu : affiché en gris, sans erreur' },
    sm.button('primary', { id: 'b_primary', style: 'primary' }),
    sm.button('secondary', { id: 'b_secondary', style: 'secondary' }),
    sm.button('outline', { id: 'b_outline', style: 'outline' }),
    sm.button('danger', { id: 'b_danger', style: 'danger' }),
    { type: 'button', id: 'b_nolabel' }, // sans label : le libellé est l'id
    sm.button('Fermer', { id: 'close:widgets', style: 'outline' }),
  ], { title: 'Tous les éléments' });
}

function pageForm(reset = false) {
  sm.screen('form', [
    sm.input('name', 'Nom de la tâche', { default: 'sauvegarde', placeholder: 'ex. sauvegarde' }),
    sm.input('secret', 'Mot de passe (secret)', { secret: true }),
    sm.input('port', 'Port (clavier numérique)', { default: '22', numeric: true }),
    sm.select('mode', [['Rapide', 'fast'], ['Complet', 'full']], { label: 'Mode (libellé=valeur)', default: 'fast' }),
    sm.select('proto', ['ssh', 'sftp', 'rsync'], { label: 'Protocole (options simples)' }),
    sm.checkbox('dry', 'Simulation uniquement', true),
    sm.checkbox('verbose', 'Verbeux', false),
    sm.button('Valider', { id: 'submit' }),
    sm.button('Réinitialiser', { id: 'reset_form', style: 'secondary' }),
    sm.button('Supprimer (confirmation par défaut)', { id: 'delete_default', style: 'danger', confirm: true }),
    sm.button('Supprimer (message)', { id: 'delete_msg', style: 'danger', confirm: 'Supprimer définitivement ?' }),
    sm.button('Fermer', { id: 'close:form', style: 'outline' }),
  ], { title: 'Formulaire', reset });
}

function pageLog(note) {
  sm.screen('log', [
    sm.text(note, 'muted'),
    sm.button('Ajouter une ligne (append)', { id: 'log_add' }),
    sm.button('Retirer le titre (title: null)', { id: 'log_untitle', style: 'secondary' }),
    sm.button('Tout remplacer (replace)', { id: 'log_replace', style: 'secondary' }),
    sm.button('Fermer (clear)', { id: 'close:log', style: 'outline' }),
  ], { title: 'Journal' });
}

async function pageProgress() {
  for (let i = 0; i <= 10; i++) {
    sm.screen('progress', [sm.progress('Traitement', { value: i / 10, text: `${i * 10} %` })], { title: 'Progression' });
    await sm.sleep();
  }
  sm.screen('progress', [sm.progress('Finalisation', { text: 'en cours...' })], { title: 'Progression' });
  await sm.sleep();
  sm.screen('progress', [
    sm.text('Terminé', 'success'),
    sm.button('Fermer', { id: 'close:progress', style: 'outline' }),
  ], { title: 'Progression' });
}

function pageLimits() {
  sm.screen('limits', [
    sm.text("Chaque bouton illustre un cas particulier ; les résultats s'ajoutent sous les boutons.", 'muted'),
    sm.button('Texte brut coloré', { id: 'raw_text', style: 'secondary' }),
    sm.button('JSON invalide', { id: 'bad_json', style: 'secondary' }),
    sm.button('Terminateur ST', { id: 'st_block', style: 'secondary' }),
    sm.button('Bloc sans widgets[]', { id: 'bare', style: 'secondary' }),
    sm.button('Écran sans id', { id: 'no_id', style: 'secondary' }),
    sm.button('Bloc de 1,1 Mo', { id: 'oversize', style: 'secondary' }),
    sm.button('Caractères spéciaux', { id: 'unicode', style: 'secondary' }),
    sm.button('Ping', { id: 'ping', style: 'secondary' }),
    sm.button('Fermer', { id: 'close:limits', style: 'outline' }),
  ], { title: 'Cas limites' });
}

function pageV1() {
  // Protocole v1 : layout/theme/state/on/scripts, interpolation, tuxjson, mode update.
  sm.emit({
    v: 1, id: 'v1', title: 'Protocole v1', mode: 'replace',
    layout: { type: 'grid', columns: { xs: 1, md: 2 } }, theme: { accent: '#E53935' },
    state: { n: 0 },
    scripts: { tuxjson: { inc: {
      state: { n: '{{state.n + 1}}' },
      setWidget: { counter: { text: 'Compteur : {{state.n}}' } },
    } } },
    on: { click: [
      { match: '#v1_inc', lang: 'tuxjson', code: { call: 'inc' } },
      { match: '#v1_patch', lang: 'tuxjson', code: { update: {
        v1: { mode: 'update', widgets: [
          { id: 'counter', text: 'Patch appliqué. Compteur : {{state.n}}' },
        ] },
      } } },
    ] },
    widgets: [
      { type: 'text', id: 'counter', text: 'Compteur : {{state.n}}', span: 2, order: 1 },
      { type: 'image', src: sm.iconFile(path.join(ICONS, 'bell.svg')), width: 32, alt: 'Pastèque' },
      { ...sm.table(['Table dense'], [['oui']]), dense: true, class: 'compact' },
      { type: 'input', id: 'who', kind: 'text', label: 'Nom', default: 'Tux', show: 'xs' },
      { type: 'row', children: [sm.text('rangée')] },
      { type: 'column', children: [sm.text('colonne')] },
      { type: 'grid', columns: 2, children: [sm.text('case')] },
      { type: 'tabs', children: [{ ...sm.text('onglet'), label: 'Un' }] },
      sm.button('Incrémenter (tuxjson)', { id: 'v1_inc' }),
      sm.button('Mettre à jour (tuxjson)', { id: 'v1_patch', style: 'secondary' }),
      sm.button('Fermer', { id: 'close:v1', style: 'outline' }),
    ],
  });
}

function pageIcons() {
  sm.screen('icons', [
    sm.text('Icônes PNG et SVG sur les boutons, dans la confirmation et sur le titre de la carte.', 'muted'),
    sm.button('SVG (fichier)', { id: 'b_icon_svg', icon: sm.iconFile(path.join(ICONS, 'star.svg')) }),
    sm.button('SVG brut', { id: 'b_icon_raw', style: 'secondary', icon: SVG_RAW }),
    sm.button('PNG (fichier)', { id: 'b_icon_png', style: 'outline', icon: sm.iconFile(path.join(ICONS, 'check.png')) }),
    sm.button('Avec confirmation', { id: 'b_icon_confirm', style: 'danger', confirm: "L'icône est aussi dans cette fenêtre.", icon: SVG_RAW }),
    sm.button('Icône invalide (ignorée)', { id: 'b_icon_bad', style: 'secondary', icon: "ceci n'est pas une image" }),
    sm.button("Retirer l'icône de la carte", { id: 'icon_remove', style: 'outline' }),
    sm.button('Fermer', { id: 'close:icons', style: 'outline' }),
  ], { title: 'Icônes', icon: sm.iconFile(path.join(ICONS, 'bell.svg')) });
}

function pageSend() {
  sm.screen('shell', [
    sm.text('Ces boutons envoient du texte au shell, comme si vous le tapiez. ' +
      "Le script se termine donc ici : c'est le shell qui les reçoit.", 'muted'),
    sm.button('uptime', { send: 'uptime', style: 'secondary' }),
    sm.button('echo (sans Entrée)', { send: 'echo bonjour', newline: false, style: 'outline' }),
    sm.button('Relancer la démo', { send: 'node demo_complete.js', style: 'primary' }),
  ], { title: 'Boutons « send »' });
}

// ---------------------------------------------------------------- actions

function showResult(title, ...widgets) {
  sm.screen('result', [...widgets, sm.button('Fermer', { id: 'close:result', style: 'outline' })], { title });
}

function onSubmit(v) {
  showResult('Valeurs reçues', sm.kv({
    name: v.name,
    secret: `(${String(v.secret || '').length} caractères)`,
    port: v.port,
    mode: v.mode,
    proto: v.proto,
    dry: v.dry,
    verbose: v.verbose,
  }));
}

async function onLimits(button) {
  let note;
  switch (button) {
    case 'raw_text':
      process.stdout.write('\x1b[1;32mTexte vert gras\x1b[0m, \x1b[31mrouge\x1b[0m, \x1b[38;5;208morange 256 couleurs\x1b[0m\n');
      note = "Texte ANSI envoyé : voir l'onglet Brut.";
      break;
    case 'bad_json':
      // Aucun bloc valide ne doit suivre : il effacerait aussitôt la carte d'erreur.
      sm.emitRaw('{"v":1,"id":"x","widgets":[');
      console.log("JSON invalide envoyé : la carte d'erreur reste affichée jusqu'au prochain bloc valide.");
      return;
    case 'st_block':
      sm.emit({ v: 1, id: 'limits', mode: 'append', widgets: [sm.text('Bloc terminé par ESC \\ (ST) reçu.', 'success')] }, true);
      return;
    case 'bare':
      sm.bare(sm.text("Bloc sans « widgets » : l'élément est le bloc lui-même (carte « main »).", 'success'));
      note = 'Élément seul envoyé (carte « main »).';
      break;
    case 'no_id': // un bloc sans « id » s'adresse à la carte « main »
      sm.emit({ v: 1, title: 'Écran sans id', widgets: [
        sm.text("Bloc avec widgets mais sans id : la carte s'appelle « main »."),
        sm.button('Fermer', { id: 'close:main', style: 'outline' })] });
      note = 'Écran sans id envoyé (carte « main »).';
      break;
    case 'oversize':
      sm.emitRaw('x'.repeat(1100000)); // dépasse la limite de 1 Mo : ignoré par l'application
      note = "Bloc de 1,1 Mo envoyé : ignoré par l'application, signalé dans l'onglet Brut.";
      break;
    case 'unicode': {
      const special = 'Accents é à ç, « guillemets », "droits", antislash \\, japonais 日本語, émoji 😀';
      sm.screen('unicode', [sm.text(`Ligne 1\nLigne 2 : ${special}`),
        sm.button('Fermer', { id: 'close:unicode', style: 'outline' })], { title: 'Caractères spéciaux' });
      note = 'Texte avec caractères spéciaux affiché dans la carte « unicode ».';
      break;
    }
    default: { // ping
      sm.emit({ v: 1, ping: true });
      const ev = await sm.readEvent(2);
      note = ev && ev.event === 'hello' ? `hello reçu : ${ev.app}, protocole ${ev.protocol}` : 'aucune réponse au ping';
    }
  }
  sm.append('limits', [sm.text(note, 'muted')]);
}

// ---------------------------------------------------------------- boucle principale

async function main() {
  if (!(await sm.detect())) {
    console.log("L'application TuxedoSSH ne répond pas : cette démo a besoin de son onglet « Interprété ».");
    return 1;
  }
  menu();
  for (;;) {
    const ev = await sm.readEvent();
    if (ev === null) return 0;
    if (ev.event !== 'click') continue;
    const b = ev.button || '';
    if (b === 'widgets') pageWidgets();
    else if (b === 'form') pageForm();
    else if (b === 'log') { logCount = 0; pageLog('Journal vide.'); }
    else if (b === 'progress') await pageProgress();
    else if (b === 'limits') pageLimits();
    else if (b === 'v1') pageV1();
    else if (b === 'v1_inc' || b === 'v1_patch') { /* handlers tuxjson côté client : aucun click envoyé */ }
    else if (b === 'icons') pageIcons();
    else if (b === 'icon_remove') {
      // « icon »: null retire l'icône de la carte ; comme pour title, le bloc doit comporter « widgets »
      sm.emit({ v: 1, id: 'icons', icon: null, mode: 'append', widgets: [sm.text("Icône de la carte retirée (icon: null).", 'muted')] });
    }
    else if (b.startsWith('b_icon')) sm.append('icons', [sm.text(`Clic reçu : ${b}`, 'muted')]);
    else if (b === 'send') { pageSend(); return 0; }
    else if (b.startsWith('b_')) sm.append('widgets', [sm.text(`Clic reçu : ${b}`, 'muted')]);
    else if (b === 'submit') onSubmit(ev.values || {});
    else if (b === 'reset_form') pageForm(true);
    else if (b === 'delete_default') showResult('Suppression', sm.text('Suppression confirmée (confirmation par défaut).', 'warning'));
    else if (b === 'delete_msg') showResult('Suppression', sm.text('Suppression confirmée (message personnalisé).', 'warning'));
    else if (b === 'log_add') { logCount += 1; sm.append('log', [sm.text(`Ligne ${logCount} ajoutée`, 'code')]); }
    // « title »: null retire le titre ; le bloc doit comporter « widgets » (ici : un message ajouté)
    else if (b === 'log_untitle') sm.emit({ v: 1, id: 'log', title: null, mode: 'append', widgets: [sm.text('Titre retiré (title: null).', 'muted')] });
    else if (b === 'log_replace') { logCount = 0; pageLog('Contenu remplacé (le journal repart de zéro).'); }
    else if (['raw_text', 'bad_json', 'st_block', 'bare', 'no_id', 'oversize', 'unicode', 'ping'].includes(b)) await onLimits(b);
    else if (b.startsWith('close:')) sm.clear(b.slice('close:'.length));
    else if (b === 'exit_session' || b === 'exit_app') {
      // le serveur ordonne la sortie : « session » revient à la liste des connexions, « app » quitte l'application
      sm.exitClient(b === 'exit_app' ? 'app' : 'session');
      return 0;
    }
    else if (b === 'quit') {
      for (const id of ['menu', 'widgets', 'form', 'result', 'log', 'progress', 'limits', 'v1', 'unicode', 'icons', 'main', 'shell']) sm.clear(id);
      console.log('Au revoir.');
      return 0;
    }
  }
}

(async () => {
  const restore = sm.noEcho();
  try {
    process.exitCode = await main();
  } finally {
    restore();
    sm.close();
  }
})();
