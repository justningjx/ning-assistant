"""轻量记忆：SQLite 保存对话与用户偏好。"""
import sqlite3, time
class Memory:
    def __init__(self, path="ning_memory.db"):
        self.db = sqlite3.connect(path)
        self.db.executescript("""
        CREATE TABLE IF NOT EXISTS messages(id INTEGER PRIMARY KEY, partner TEXT, role TEXT, content TEXT, ts REAL);
        CREATE TABLE IF NOT EXISTS facts(key TEXT PRIMARY KEY, value TEXT);""")
    def add(self, partner, role, content):
        self.db.execute("INSERT INTO messages(partner,role,content,ts) VALUES(?,?,?,?)",
                        (partner, role, content, time.time())); self.db.commit()
    def history(self, partner, limit=20):
        rows = self.db.execute("SELECT role,content FROM messages WHERE partner=? ORDER BY id DESC LIMIT ?",
                               (partner, limit)).fetchall()
        return [{"role":r,"content":c} for r,c in reversed(rows)]
    def remember(self, key, value):
        self.db.execute("INSERT OR REPLACE INTO facts VALUES(?,?)",(key,value)); self.db.commit()
    def recall(self, key):
        row = self.db.execute("SELECT value FROM facts WHERE key=?",(key,)).fetchone()
        return row[0] if row else None
