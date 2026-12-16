// Régénère les PNG des maquettes à partir de mockups.html.
// Usage : node docs/mockups/source/render.js   (nécessite le paquet "playwright")
const path = require('path');
const { chromium } = require('playwright');

const SRC = 'file://' + path.resolve(__dirname, 'mockups.html');
const OUT = path.resolve(__dirname, '..');
const NAMES = ['00-connexion', '01-accueil', '02-depenses', '03-caisse', '04-avances',
  '05-historique', '06-form-depense', '07-form-caisse', '08-form-remboursement', '09-rapports'];

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1960, height: 1700 }, deviceScaleFactor: 2 });
  await page.goto(SRC);
  await page.waitForTimeout(300);
  for (let i = 0; i < NAMES.length; i++) {
    await page.locator(`#s${i} .ph`).screenshot({ path: path.join(OUT, `${NAMES[i]}.png`) });
  }
  await page.screenshot({ path: path.join(OUT, 'planche.png'), fullPage: true });
  await browser.close();
})();
