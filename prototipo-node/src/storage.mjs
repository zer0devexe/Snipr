import fs from 'node:fs';

// Solo guardamos datos del anuncio (nunca del vendedor): id, título, precio, fecha y enlace.
export function loadDb(dbFile) {
  if (!fs.existsSync(dbFile)) return {};
  try {
    return JSON.parse(fs.readFileSync(dbFile, 'utf8'));
  } catch {
    return {};
  }
}

export function saveDb(dbFile, db) {
  const tmp = `${dbFile}.tmp`;
  fs.writeFileSync(tmp, JSON.stringify(db, null, 1), 'utf8');
  fs.renameSync(tmp, dbFile);
}
