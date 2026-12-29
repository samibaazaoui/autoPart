const { app, BrowserWindow, protocol, net, ipcMain, safeStorage } = require('electron');
const path = require('path');
const fs = require('fs');
const { pathToFileURL } = require('url');

const root = path.join(__dirname, '../dist/frontend/browser');

protocol.registerSchemesAsPrivileged([
  { scheme: 'app', privileges: { standard: true, secure: true, supportFetchAPI: true } }
]);

// Identifiants « Se souvenir de moi », chiffrés sur le disque
const credsFile = () => path.join(app.getPath('userData'), 'login.bin');

ipcMain.handle('creds:get', () => {
  try { return JSON.parse(safeStorage.decryptString(fs.readFileSync(credsFile()))); }
  catch { return null; }
});

ipcMain.handle('creds:set', (_event, data) => {
  if (!data) return fs.rmSync(credsFile(), { force: true });
  if (safeStorage.isEncryptionAvailable()) {
    fs.writeFileSync(credsFile(), safeStorage.encryptString(JSON.stringify(data)));
  }
});

function createWindow() {
  const win = new BrowserWindow({
    width: 1280,
    height: 800,
    autoHideMenuBar: true,
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      preload: path.join(__dirname, 'preload.js')
    }
  });
  win.loadURL(app.isPackaged ? 'app://autopart/' : 'http://localhost:4200');
}

app.whenReady().then(() => {
  protocol.handle('app', (request) => {
    const { pathname } = new URL(request.url);
    let file = path.join(root, decodeURIComponent(pathname));
    // Routes Angular (/login...) : renvoyer index.html
    if (!file.startsWith(root) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) {
      file = path.join(root, 'index.html');
    }
    return net.fetch(pathToFileURL(file).toString());
  });
  createWindow();
});

app.on('window-all-closed', () => app.quit());