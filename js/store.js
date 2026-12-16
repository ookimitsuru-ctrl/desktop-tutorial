// 貼った音楽をこの端末の IndexedDB に保存する（音源や画像のファイルごと）
const DB_NAME = 'otopin';
const STORE = 'pins';
let dbPromise = null;
let memory = null; // IndexedDB が使えない時の退避先（ページを閉じると消える）

function open() {
  if (!dbPromise) {
    dbPromise = new Promise((resolve, reject) => {
      const req = indexedDB.open(DB_NAME, 1);
      req.onupgradeneeded = () => req.result.createObjectStore(STORE, { keyPath: 'id' });
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => reject(req.error);
    });
  }
  return dbPromise;
}

async function tx(mode, fn) {
  const db = await open();
  return new Promise((resolve, reject) => {
    const t = db.transaction(STORE, mode);
    const req = fn(t.objectStore(STORE));
    t.oncomplete = () => resolve(req && req.result);
    t.onerror = () => reject(t.error);
    t.onabort = () => reject(t.error);
  });
}

export const isPersistent = () => memory == null;

export async function allPins() {
  try {
    const list = await tx('readonly', (s) => s.getAll());
    return list.sort((a, b) => a.createdAt - b.createdAt);
  } catch {
    memory ??= new Map();
    return [...memory.values()];
  }
}

export async function savePin(pin) {
  if (memory) return void memory.set(pin.id, pin);
  try {
    await tx('readwrite', (s) => s.put(pin));
  } catch {
    memory = new Map([[pin.id, pin]]);
  }
}

export async function deletePin(id) {
  if (memory) return void memory.delete(id);
  await tx('readwrite', (s) => s.delete(id));
}
