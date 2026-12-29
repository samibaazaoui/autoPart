const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('creds', {
  get: () => ipcRenderer.invoke('creds:get'),
  set: (data) => ipcRenderer.invoke('creds:set', data)
});