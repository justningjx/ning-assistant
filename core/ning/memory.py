"""长期记忆 + 目标：SQLite 保存对话、用户事实与目标。"""
import sqlite3, time, uuid
class Memory:
    def __init__(self, path="ning_memory.db"):
        self.db = sqlite3.connect(path)
        self.db.executescript("""
        CREATE TABLE IF NOT EXISTS messages(id INTEGER PRIMARY KEY, partner TEXT, role TEXT, content TEXT, ts REAL);
        CREATE TABLE IF NOT EXISTS facts(key TEXT PRIMARY KEY, value TEXT);
        CREATE TABLE IF NOT EXISTS fact_list(id TEXT PRIMARY KEY, text TEXT, ts REAL);
        CREATE TABLE IF NOT EXISTS goals(id TEXT PRIMARY KEY, title TEXT, notes TEXT, done INTEGER, ts REAL);
        CREATE TABLE IF NOT EXISTS notes(id INTEGER PRIMARY KEY, text TEXT, ts REAL);""")
    # 对话
    def add(self, partner, role, content):
        self.db.execute("INSERT INTO messages(partner,role,content,ts) VALUES(?,?,?,?)",
                        (partner, role, content, time.time())); self.db.commit()
    def history(self, partner, limit=20):
        rows = self.db.execute("SELECT role,content FROM messages WHERE partner=? ORDER BY id DESC LIMIT ?",
                               (partner, limit)).fetchall()
        return [{"role":r,"content":c} for r,c in reversed(rows)]
    # 键值事实（兼容 v0.1）
    def remember(self, key, value):
        self.db.execute("INSERT OR REPLACE INTO facts VALUES(?,?)",(key,value)); self.db.commit()
    def recall(self, key):
        row = self.db.execute("SELECT value FROM facts WHERE key=?",(key,)).fetchone()
        return row[0] if row else None
    # 长期记忆列表
    def remember_fact(self, text):
        text = text.strip()
        if not text: return
        if self.db.execute("SELECT 1 FROM fact_list WHERE text=?",(text,)).fetchone(): return
        self.db.execute("INSERT INTO fact_list VALUES(?,?,?)",
                        (uuid.uuid4().hex[:8], text, time.time())); self.db.commit()
    def facts(self):
        return [r[0] for r in self.db.execute("SELECT text FROM fact_list ORDER BY ts")]
    def forget_fact(self, fid):
        self.db.execute("DELETE FROM fact_list WHERE id=?",(fid,)); self.db.commit()
    # 目标
    def add_goal(self, title):
        gid = uuid.uuid4().hex[:8]
        self.db.execute("INSERT INTO goals VALUES(?,?,?,?,?)",(gid,title,"",0,time.time()))
        self.db.commit(); return gid
    def goals(self):
        return [{"id":r[0],"title":r[1],"notes":r[2],"done":bool(r[3])}
                for r in self.db.execute("SELECT id,title,notes,done FROM goals ORDER BY ts")]
    def goal_progress(self, gid, note):
        row = self.db.execute("SELECT notes FROM goals WHERE id=?",(gid,)).fetchone()
        if not row: raise KeyError(gid)
        notes = (row[0]+"\n" if row[0] else "") + "· " + note
        self.db.execute("UPDATE goals SET notes=? WHERE id=?",(notes,gid)); self.db.commit()
    def goal_done(self, gid, done=True):
        self.db.execute("UPDATE goals SET done=? WHERE id=?",(1 if done else 0,gid)); self.db.commit()
    # 笔记
    def add_note(self, text):
        self.db.execute("INSERT INTO notes(text,ts) VALUES(?,?)",(text,time.time())); self.db.commit()
    def notes(self):
        return [r[0] for r in self.db.execute("SELECT text FROM notes ORDER BY id")]
