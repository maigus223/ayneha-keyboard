// Construit app/src/main/assets/ayneha_mots.tsv à partir des données du Dico (site ayneha.org).
// Une ligne par mot AYNEHA distinct : mot (ordre logique)<TAB>sens français<TAB>1 si le mot est une entrée entière, sinon 0
global.window = global;
require(process.argv[2] + '/dico/ayneha.js');
require(process.argv[2] + '/dico/donnees.js');
const A = window.Ayneha, D = window.AYNEHA_DICO;
const LETTRE = c => { const p = c.codePointAt(0); return p >= 0x10FF7C && p <= 0x10FFDB; };
const mots = new Map();
D.mots.forEach(m => {
  const ay = A.transcribe(m.l).text;
  const parts = [...ay].reduce((acc, c) => { if (LETTRE(c)) acc[acc.length - 1] += c; else if (acc[acc.length - 1]) acc.push(''); return acc; }, ['']).filter(Boolean);
  const entier = parts.length === 1 && [...ay].every(LETTRE);
  parts.forEach(w => {
    const e = mots.get(w);
    if (!e || (entier && !e.entier)) mots.set(w, { fr: m.fr, entier });
  });
});
const lignes = [...mots].map(([w, e]) => w + '\t' + e.fr.replace(/[\t\n]/g, ' ') + '\t' + (e.entier ? 1 : 0));
require('fs').writeFileSync(process.argv[3], lignes.join('\n') + '\n');
console.log(lignes.length + ' mots');
