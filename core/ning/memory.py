"""长期记忆 + 目标 + 会话：SQLite 保存。

对话按会话 id 区分：主聊天固定为 "main"，每个侧聊（side chat）有自己的
id 与标题，互不串话；长期记忆（facts）、目标（goals）、笔记（notes）
全助手共享。另有空间（spaces）与资源（resources）存储。
"""
import sqlite3, time, uuid

MAIN = "main"


class Memory:
    def __init__(self, path="ning_memory.db"):
        self.db = sqlite3.connect(path)
        self._migrate_messages()
        self.db.executescript("""
        CREATE TABLE IF NOT EXISTS conversations(
            id TEXT PRIMARY KEY, title TEXT, kind TEXT,
            archived INTEGER DEFAULT 0, created REAL, updated REAL);
        CREATE TABLE IF NOT EXISTS messages(
            id INTEGER PRIMARY KEY, conversation_id TEXT, role TEXT,
            content TEXT, ts REAL);
        CREATE TABLE IF NOT EXISTS facts(key TEXT PRIMARY KEY, value TEXT);
        CREATE TABLE IF NOT EXISTS fact_list(id TEXT PRIMARY KEY, text TEXT, ts REAL);
        CREATE TABLE IF NOT EXISTS goals(id TEXT PRIMARY KEY, title TEXT, notes TEXT, done INTEGER, ts REAL);
        CREATE TABLE IF NOT EXISTS notes(id INTEGER PRIMARY KEY, text TEXT, ts REAL);
        CREATE TABLE IF NOT EXISTS reminders(
            id INTEGER PRIMARY KEY, text TEXT, due REAL, ts REAL);
        CREATE TABLE IF NOT EXISTS birthdays(
            name TEXT, month INTEGER, day INTEGER, source TEXT,
            PRIMARY KEY(name, month, day));
        CREATE TABLE IF NOT EXISTS spaces(
            id TEXT PRIMARY KEY, name TEXT, description TEXT, ts REAL);
        CREATE TABLE IF NOT EXISTS resources(
            id TEXT PRIMARY KEY, space_id TEXT, title TEXT, kind TEXT,
            ref TEXT, ts REAL);""")
        self._ensure_conversation(MAIN, "主聊天", "main")
        self.db.commit()

    def _migrate_messages(self):
        """旧版 messages 表没有 conversation_id 列时，旧记录归入主聊天。"""
        cols = [r[1] for r in self.db.execute("PRAGMA table_info(messages)")]
        if cols and "conversation_id" not in cols:
            self.db.execute("ALTER TABLE messages RENAME TO messages_old")
            self.db.execute(
                "CREATE TABLE messages(id INTEGER PRIMARY KEY,"
                " conversation_id TEXT, role TEXT, content TEXT, ts REAL)")
            self.db.execute(
                "INSERT INTO messages(conversation_id,role,content,ts)"
                " SELECT 'main',role,content,ts FROM messages_old")
            self.db.execute("DROP TABLE messages_old")
            self.db.commit()

    # ---------- 会话（主聊天 / 侧聊） ----------
    def _ensure_conversation(self, cid, title="", kind="side"):
        now = time.time()
        self.db.execute(
            "INSERT OR IGNORE INTO conversations VALUES(?,?,?,0,?,?)",
            (cid, title or cid, kind, now, now))

    def create_side_chat(self, title="新侧聊"):
        cid = uuid.uuid4().hex[:8]
        now = time.time()
        self.db.execute("INSERT INTO conversations VALUES(?,?,?,0,?,?)",
                        (cid, title, "side", now, now))
        self.db.commit()
        return cid

    def conversations(self, include_archived=False):
        sql = "SELECT id,title,kind,archived FROM conversations"
        if not include_archived:
            sql += " WHERE archived=0"
        sql += " ORDER BY kind='side', updated DESC"
        return [{"id": r[0], "title": r[1], "kind": r[2], "archived": bool(r[3])}
                for r in self.db.execute(sql)]

    def side_chats(self, include_archived=False):
        return [c for c in self.conversations(include_archived)
                if c["kind"] == "side"]

    def conversation(self, cid):
        row = self.db.execute(
            "SELECT id,title,kind,archived FROM conversations WHERE id=?",
            (cid,)).fetchone()
        if not row:
            return None
        return {"id": row[0], "title": row[1], "kind": row[2],
                "archived": bool(row[3])}

    def rename_conversation(self, cid, title):
        self.db.execute("UPDATE conversations SET title=? WHERE id=?",
                        (title, cid))
        self.db.commit()

    def archive_side_chat(self, cid, archived=True):
        if cid == MAIN:
            raise ValueError("主聊天不能归档")
        self.db.execute("UPDATE conversations SET archived=? WHERE id=?",
                        (1 if archived else 0, cid))
        self.db.commit()

    def delete_side_chat(self, cid):
        if cid == MAIN:
            raise ValueError("主聊天不能删除")
        self.db.execute("DELETE FROM messages WHERE conversation_id=?", (cid,))
        self.db.execute("DELETE FROM conversations WHERE id=?", (cid,))
        self.db.commit()

    # ---------- 对话记录 ----------
    def add(self, conversation_id, role, content):
        self._ensure_conversation(conversation_id)
        self.db.execute(
            "INSERT INTO messages(conversation_id,role,content,ts)"
            " VALUES(?,?,?,?)",
            (conversation_id, role, content, time.time()))
        self.db.execute("UPDATE conversations SET updated=? WHERE id=?",
                        (time.time(), conversation_id))
        self.db.commit()

    def history(self, conversation_id=MAIN, limit=20):
        rows = self.db.execute(
            "SELECT role,content FROM messages WHERE conversation_id=?"
            " ORDER BY id DESC LIMIT ?",
            (conversation_id, limit)).fetchall()
        return [{"role": r, "content": c} for r, c in reversed(rows)]

    # ---------- 键值事实（兼容旧版） ----------
    def remember(self, key, value):
        self.db.execute("INSERT OR REPLACE INTO facts VALUES(?,?)", (key, value))
        self.db.commit()

    def recall(self, key):
        row = self.db.execute("SELECT value FROM facts WHERE key=?",
                              (key,)).fetchone()
        return row[0] if row else None

    # ---------- 长期记忆列表 ----------
    def remember_fact(self, text):
        text = text.strip()
        if not text:
            return
        if self.db.execute("SELECT 1 FROM fact_list WHERE text=?",
                           (text,)).fetchone():
            return
        self.db.execute("INSERT INTO fact_list VALUES(?,?,?)",
                        (uuid.uuid4().hex[:8], text, time.time()))
        self.db.commit()

    def facts(self):
        return [r[0] for r in
                self.db.execute("SELECT text FROM fact_list ORDER BY ts")]

    def forget_fact(self, fid):
        self.db.execute("DELETE FROM fact_list WHERE id=?", (fid,))
        self.db.commit()

    # ---------- 目标 ----------
    def add_goal(self, title):
        gid = uuid.uuid4().hex[:8]
        self.db.execute("INSERT INTO goals VALUES(?,?,?,?,?)",
                        (gid, title, "", 0, time.time()))
        self.db.commit()
        return gid

    def goals(self):
        return [{"id": r[0], "title": r[1], "notes": r[2], "done": bool(r[3])}
                for r in self.db.execute(
                    "SELECT id,title,notes,done FROM goals ORDER BY ts")]

    def goal_progress(self, gid, note):
        row = self.db.execute("SELECT notes FROM goals WHERE id=?",
                              (gid,)).fetchone()
        if not row:
            raise KeyError(gid)
        notes = (row[0] + "\n" if row[0] else "") + "· " + note
        self.db.execute("UPDATE goals SET notes=? WHERE id=?", (notes, gid))
        self.db.commit()

    def goal_done(self, gid, done=True):
        self.db.execute("UPDATE goals SET done=? WHERE id=?",
                        (1 if done else 0, gid))
        self.db.commit()

    # ---------- 笔记 ----------
    def add_note(self, text):
        self.db.execute("INSERT INTO notes(text,ts) VALUES(?,?)",
                        (text, time.time()))
        self.db.commit()

    def notes(self):
        return [r[0] for r in self.db.execute("SELECT text FROM notes ORDER BY id")]

    # ---------- 提醒（本机小脑 v0.6.9：先存本机，Python 版不自己弹窗） ----------
    def add_reminder(self, text, due_ts):
        self.db.execute("INSERT INTO reminders(text,due,ts) VALUES(?,?,?)",
                        (text, float(due_ts), time.time()))
        self.db.commit()

    def reminders(self, upcoming_only=True):
        rows = self.db.execute(
            "SELECT text,due FROM reminders ORDER BY due").fetchall()
        now = time.time()
        return [{"text": t, "due": d} for t, d in rows
                if not upcoming_only or d > now - 60]

    # ---------- 生日（本机小脑 v0.6.9：当天问候、提前一天提醒） ----------
    def save_birthday(self, name, month, day, source="manual"):
        self.db.execute("INSERT OR REPLACE INTO birthdays VALUES(?,?,?,?)",
                        (name, int(month), int(day), source))
        self.db.commit()

    def birthdays(self):
        return [{"name": n, "month": m, "day": d, "source": s}
                for n, m, d, s in self.db.execute(
                    "SELECT name,month,day,source FROM birthdays"
                    " ORDER BY month,day,name")]

    # ---------- 空间与资源 ----------
    def create_space(self, name, description=""):
        sid = uuid.uuid4().hex[:8]
        self.db.execute("INSERT INTO spaces VALUES(?,?,?,?)",
                        (sid, name, description, time.time()))
        self.db.commit()
        return sid

    def spaces(self):
        return [{"id": r[0], "name": r[1], "description": r[2]}
                for r in self.db.execute(
                    "SELECT id,name,description FROM spaces ORDER BY ts")]

    def add_resource(self, space_id, title, ref="", kind="link"):
        rid = uuid.uuid4().hex[:8]
        self.db.execute("INSERT INTO resources VALUES(?,?,?,?,?,?)",
                        (rid, space_id, title, kind, ref, time.time()))
        self.db.commit()
        return rid

    def resources(self, space_id=None):
        sql = "SELECT id,space_id,title,kind,ref FROM resources"
        args = ()
        if space_id:
            sql += " WHERE space_id=?"
            args = (space_id,)
        sql += " ORDER BY ts"
        return [{"id": r[0], "space_id": r[1], "title": r[2],
                 "kind": r[3], "ref": r[4]}
                for r in self.db.execute(sql, args)]
