#!/usr/bin/env node
'use strict';
/* salut.js : un champ « Prénom » et deux boutons (Bonjour / Au revoir).
 * À lancer dans une session ouverte depuis l'application TuxedoSSH :  node salut.js
 * Arrêt : bouton Ctrl+C de l'application. */
const sm = require('./tuxssh');

function show(message, style = 'success') {
  const widgets = [
    sm.input('prenom', 'Prénom', { placeholder: 'Votre prénom' }),
    sm.button('Bonjour', { id: 'bonjour' }),
    sm.button('Au revoir', { id: 'aurevoir', style: 'secondary' }),
  ];
  if (message) widgets.push(sm.text(message, style));
  sm.screen('salut', widgets, { title: 'Salutations' }); // même id : la carte est mise à jour, la saisie est conservée
}

(async () => {
  const restore = sm.noEcho();
  try {
    if (!(await sm.detect())) {
      console.log("L'application TuxedoSSH ne répond pas : ce script nécessite son onglet « Interprété ».");
      process.exitCode = 1;
      return;
    }
    show();
    for (;;) {
      const ev = await sm.readEvent();
      if (ev === null) break;
      if (ev.event !== 'click') continue;
      const prenom = String((ev.values || {}).prenom || '').trim();
      if (!prenom) show("Saisissez d'abord un prénom.", 'warning');
      else if (ev.button === 'bonjour') show(`Bonjour ${prenom} !`);
      else if (ev.button === 'aurevoir') show(`Au revoir ${prenom} !`);
    }
  } finally {
    restore();
    sm.close();
  }
})();
