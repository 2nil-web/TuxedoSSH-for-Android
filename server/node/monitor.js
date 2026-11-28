#!/usr/bin/env node
'use strict';
/*
 * monitor.js : moniteur système en temps réel, en Node.js (Linux).
 * Illustre la boucle « événements + minuterie » : la carte se met à jour toute seule (même id = mise à jour sur
 * place, sans déplacer la vue) pendant que les boutons restent réactifs.
 *
 *   node monitor.js [intervalle_secondes]        (2 par défaut)
 */
const fs = require('fs');
const os = require('os');
const sm = require('./tuxssh');

const INTERVAL = process.argv[2] ? parseFloat(process.argv[2]) : 2;
let paused = false;
let events = 0;
let prev = null;

const hms = () => new Date().toTimeString().slice(0, 8);

/** Utilisation du CPU depuis le dernier appel (0..1), d'après /proc/stat. */
function cpuUse() {
  const v = fs.readFileSync('/proc/stat', 'utf8').split('\n')[0].trim().split(/\s+/).slice(1, 9).map(Number);
  const idle = v[3] + v[4];
  const total = v.reduce((a, b) => a + b, 0);
  let use = 0;
  if (prev && total > prev.total) use = ((total - prev.total) - (idle - prev.idle)) / (total - prev.total);
  prev = { idle, total };
  return use;
}

function memUse() {
  const d = {};
  for (const line of fs.readFileSync('/proc/meminfo', 'utf8').split('\n')) {
    const m = line.match(/^(\w+):\s+(\d+)/);
    if (m) d[m[1]] = Number(m[2]);
  }
  return (d.MemTotal - d.MemAvailable) / d.MemTotal;
}

function diskUse() {
  const s = fs.statfsSync('/'); // Node 18.15+
  return 1 - s.bavail / s.blocks;
}

function draw() {
  const cpu = cpuUse();
  const mem = memUse();
  let disk = 0;
  try { disk = diskUse(); } catch (e) { /* statfsSync absent (Node < 18.15) : barre à 0 */ }
  const load = os.loadavg().map((x) => x.toFixed(2)).join(' ');
  const pct = (x) => `${Math.round(x * 100)} %`;
  sm.screen('monitor', [
    sm.kv({ Noyau: os.release(), Charge: load, 'Mise à jour': hms() + (paused ? ' (en pause)' : '') }),
    sm.progress('CPU', { value: Math.round(cpu * 100) / 100, text: pct(cpu) }),
    sm.progress('Mémoire', { value: Math.round(mem * 100) / 100, text: pct(mem) }),
    sm.progress('Disque /', { value: Math.round(disk * 100) / 100, text: pct(disk) }),
    sm.button('Rafraîchir', { id: 'refresh' }),
    sm.button(paused ? 'Reprendre' : 'Pause', { id: 'toggle', style: 'secondary' }),
    sm.button('Arrêter', { id: 'stop', style: 'danger', confirm: 'Arrêter le moniteur ?' }),
  ], { title: `Moniteur : ${os.hostname()}` });
}

/** Ajoute une ligne au journal (carte « journal », mode append). */
function note(message) {
  events += 1;
  const line = sm.text(`${hms()} : ${message}`, 'code');
  if (events === 1) sm.screen('journal', [line], { title: 'Journal' });
  else sm.append('journal', [line]);
}

async function main() {
  if (!(await sm.detect())) {
    console.log("L'application TuxedoSSH ne répond pas : ce moniteur a besoin de son onglet « Interprété ».");
    return 1;
  }
  draw();
  for (;;) {
    const ev = await sm.readEvent(INTERVAL);
    if (ev === null) {
      if (sm.eof()) return 0;
      if (!paused) draw(); // délai écoulé : mise à jour automatique
      continue;
    }
    if (ev.event !== 'click') continue;
    if (ev.button === 'refresh') { draw(); note('rafraîchi'); }
    else if (ev.button === 'toggle') { paused = !paused; draw(); note(paused ? 'pause' : 'reprise'); }
    else if (ev.button === 'stop') {
      sm.clear('monitor');
      sm.clear('journal');
      console.log('Moniteur arrêté.');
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
