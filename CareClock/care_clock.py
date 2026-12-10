#!/usr/bin/env python3
"""
Care Clock - a friendly medicine reminder for elderly users and their families.

Language : Python 3 (Tkinter + SQLite; Pillow is optional, only used for photo previews)

Run with:
    python care_clock.py

Features
--------
* Add a medicine in this exact order: name -> time -> quantity -> before/after food -> photo
* Automatic pop-up alarm with sound at the set time (Windows "winsound", no extra install)
* All taken medicine history, with search, date filters and CSV export
* Family control: a PIN locks adding/editing medicines and settings, every action is logged
* Home dashboard: clock, next-dose countdown, today's progress, today's full timeline
* Quantity per dose, units, before/with/after food rules, optional notes
* Photo of the medicine to help people who cannot read the label
* Snooze, skip, missed-dose detection, pause/archive medicines, database backup
"""

from __future__ import annotations

import csv
import datetime as dt
import hashlib
import hmac
import os
import shutil
import sqlite3
import sys
import threading
import time
import uuid
import tkinter as tk
from tkinter import filedialog, messagebox, ttk

try:  # Pillow is optional; the app still works without it.
    from PIL import Image, ImageTk

    PIL_OK = True
except Exception:  # pragma: no cover - depends on the machine
    PIL_OK = False
    Image = None
    ImageTk = None

try:
    import winsound
except Exception:  # pragma: no cover - not available outside Windows
    winsound = None


# ---------------------------------------------------------------------------
#  App constants and theme
# ---------------------------------------------------------------------------
APP_TITLE = "Care Clock"
APP_VERSION = "1.0.0"

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
DATA_DIR = os.path.join(BASE_DIR, "care_clock_data")
PHOTO_DIR = os.path.join(DATA_DIR, "photos")
DB_PATH = os.path.join(DATA_DIR, "care_clock.db")
os.makedirs(PHOTO_DIR, exist_ok=True)

FONT = "Segoe UI"

C = {
    "bg": "#eef3f9",
    "card": "#ffffff",
    "ink": "#0f172a",
    "muted": "#5b6b7f",
    "line": "#dbe4ee",
    "accent": "#0e7490",
    "accent_dark": "#155e75",
    "ok": "#15803d",
    "ok_dark": "#166534",
    "ok_bg": "#dcfce7",
    "warn": "#b45309",
    "warn_bg": "#fef3c7",
    "bad": "#b91c1c",
    "bad_dark": "#991b1b",
    "bad_bg": "#fee2e2",
    "info": "#0369a1",
    "info_bg": "#e0f2fe",
    "side": "#0f2540",
    "side_active": "#17456d",
    "side_hover": "#133454",
    "side_text": "#bac8da",
}

FOOD_OPTIONS = [
    ("before", "Before food", "Take about 15-30 minutes before a meal"),
    ("with", "With food", "Take together with a meal"),
    ("after", "After food", "Take about 15-30 minutes after a meal"),
    ("anytime", "No food rule", "It does not matter whether you have eaten"),
]
FOOD_LABEL = {key: label for key, label, _ in FOOD_OPTIONS}
FOOD_SHORT = {
    "before": "Before food",
    "with": "With food",
    "after": "After food",
    "anytime": "No food rule",
}

UNITS = ["tablet", "capsule", "ml", "drop", "puff", "sachet", "spoonful", "patch", "injection"]

SOUND_OPTIONS = [
    ("Chime (recommended)", "chime"),
    ("Simple beep", "beep"),
    ("Silent", "off"),
]

NAV = [
    ("home", "Home", "\U0001F3E0"),
    ("medicines", "Medicines", "\U0001F48A"),
    ("history", "History", "\U0001F4DC"),
    ("family", "Family", "\U0001F46A"),
    ("settings", "Settings", "\u2699"),
]

STATUS_TEXT = {
    "pending": "Upcoming",
    "taken": "Taken",
    "skipped": "Skipped",
    "missed": "Missed",
}


def font(size: int, weight: str = "normal") -> tuple:
    return (FONT, size, weight)


def parse_dt(value: str | None) -> dt.datetime | None:
    """Parse the 'YYYY-MM-DD HH:MM' format used by the database."""
    if not value:
        return None
    try:
        return dt.datetime.strptime(value, "%Y-%m-%d %H:%M")
    except (TypeError, ValueError):
        return None


def to12(hhmm: str) -> str:
    """'08:05' -> '8:05 AM'."""
    try:
        hour, minute = hhmm.split(":")
        hour = int(hour)
        minute = int(minute)
    except (AttributeError, ValueError):
        return str(hhmm)
    suffix = "AM" if hour < 12 else "PM"
    hour12 = hour % 12 or 12
    return f"{hour12}:{minute:02d} {suffix}"


def fmt_qty(value) -> str:
    try:
        number = float(value)
    except (TypeError, ValueError):
        return str(value)
    if number == int(number):
        return str(int(number))
    return f"{number:g}"


def countdown_text(target: dt.datetime | None, now: dt.datetime | None = None) -> str:
    if target is None:
        return ""
    now = now or dt.datetime.now()
    seconds = (target - now).total_seconds()
    if seconds <= 0:
        return "Due now"
    minutes = int(seconds // 60)
    if minutes < 1:
        return "in less than a minute"
    if minutes < 60:
        return f"in {minutes} min"
    hours, minutes = divmod(minutes, 60)
    if hours < 24:
        return f"in {hours} hr" + (f" {minutes} min" if minutes else "")
    days = hours // 24
    return f"in {days} day" + ("s" if days > 1 else "")


def due_label(due: str) -> str:
    when = parse_dt(due)
    if when is None:
        return str(due)
    today = dt.date.today()
    if when.date() == today:
        return f"today at {to12(when.strftime('%H:%M'))}"
    if when.date() == today + dt.timedelta(days=1):
        return f"tomorrow at {to12(when.strftime('%H:%M'))}"
    return f"{when.strftime('%d %b')} at {to12(when.strftime('%H:%M'))}"


def greeting(now: dt.datetime | None = None) -> str:
    now = now or dt.datetime.now()
    if now.hour < 12:
        return "Good morning"
    if now.hour < 17:
        return "Good afternoon"
    if now.hour < 21:
        return "Good evening"
    return "Good night"


def center_window(win: tk.Toplevel | tk.Tk, width: int, height: int) -> None:
    win.update_idletasks()
    screen_w = win.winfo_screenwidth()
    screen_h = win.winfo_screenheight()
    x = max(0, (screen_w - width) // 2)
    y = max(0, (screen_h - height) // 3)
    win.geometry(f"{width}x{height}+{x}+{y}")


def card(parent, **kwargs) -> tk.Frame:
    """A white card with a thin border, used everywhere in the UI."""
    return tk.Frame(
        parent,
        bg=C["card"],
        highlightbackground=C["line"],
        highlightthickness=1,
        bd=0,
        **kwargs,
    )


def chip(parent, text: str, fg: str, bg: str) -> tk.Label:
    return tk.Label(
        parent,
        text=text,
        font=font(9, "bold"),
        fg=fg,
        bg=bg,
        padx=8,
        pady=3,
    )


def mk_button(parent, text: str, command, kind: str = "primary", size: int = 11, **kwargs) -> tk.Button:
    """Flat, friendly buttons. kind = primary / success / danger / secondary / ghost / cardghost."""
    colors = {
        "primary": dict(
            bg=C["accent"],
            fg="white",
            activebackground=C["accent_dark"],
            activeforeground="white",
        ),
        "success": dict(
            bg=C["ok"],
            fg="white",
            activebackground=C["ok_dark"],
            activeforeground="white",
        ),
        "danger": dict(
            bg=C["bad"],
            fg="white",
            activebackground=C["bad_dark"],
            activeforeground="white",
        ),
        "secondary": dict(
            bg="white",
            fg=C["ink"],
            activebackground=C["bg"],
            activeforeground=C["ink"],
            highlightbackground=C["line"],
            highlightthickness=1,
        ),
        "ghost": dict(
            bg=C["bg"],
            fg=C["muted"],
            activebackground=C["line"],
            activeforeground=C["ink"],
        ),
        "cardghost": dict(
            bg=C["card"],
            fg=C["muted"],
            activebackground=C["bg"],
            activeforeground=C["ink"],
        ),
    }[kind]
    options = dict(
        font=font(size, "bold" if kind in ("primary", "success", "danger") else "normal"),
        bd=0,
        padx=14,
        pady=8,
        cursor="hand2",
        **colors,
    )
    options.update(kwargs)
    return tk.Button(parent, text=text, command=command, **options)


def clear_children(widget: tk.Misc) -> None:
    for child in widget.winfo_children():
        child.destroy()


# ---------------------------------------------------------------------------
#  Database (SQLite - one file, no server, no extra install)
# ---------------------------------------------------------------------------
SCHEMA = """
CREATE TABLE IF NOT EXISTS medicines(
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    name        TEXT NOT NULL,
    time        TEXT NOT NULL,                 -- HH:MM, 24 hour clock
    quantity    REAL NOT NULL DEFAULT 1,
    unit        TEXT NOT NULL DEFAULT 'tablet',
    food_rule   TEXT NOT NULL DEFAULT 'before', -- before / with / after / anytime
    photo       TEXT,                          -- path to a local photo copy
    note        TEXT DEFAULT '',
    active      INTEGER NOT NULL DEFAULT 1,
    archived    INTEGER NOT NULL DEFAULT 0,
    created_at  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS doses(
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    medicine_id INTEGER NOT NULL REFERENCES medicines(id) ON DELETE CASCADE,
    due         TEXT NOT NULL,                 -- YYYY-MM-DD HH:MM
    status      TEXT NOT NULL DEFAULT 'pending', -- pending / taken / skipped / missed
    qty         REAL,
    taken_at    TEXT,
    snooze_until TEXT,
    UNIQUE(medicine_id, due)
);

CREATE INDEX IF NOT EXISTS idx_doses_due ON doses(due);
CREATE INDEX IF NOT EXISTS idx_doses_status ON doses(status);

CREATE TABLE IF NOT EXISTS settings(
    key   TEXT PRIMARY KEY,
    value TEXT
);

CREATE TABLE IF NOT EXISTS activity(
    id     INTEGER PRIMARY KEY AUTOINCREMENT,
    ts     TEXT NOT NULL,
    actor  TEXT NOT NULL,
    action TEXT NOT NULL,
    detail TEXT DEFAULT ''
);
"""

JOIN_SQL = """
    SELECT d.id, d.medicine_id, d.due, d.status, d.qty, d.taken_at, d.snooze_until,
           m.name, m.unit, m.food_rule, m.photo, m.note, m.time AS med_time
    FROM doses d
    JOIN medicines m ON m.id = d.medicine_id
"""


class Database:
    def __init__(self, path: str = DB_PATH):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        self.path = path
        self.conn = sqlite3.connect(path)
        self.conn.row_factory = sqlite3.Row
        self.conn.execute("PRAGMA foreign_keys = ON")
        self.conn.executescript(SCHEMA)
        self.conn.commit()

    def close(self) -> None:
        try:
            self.conn.commit()
            self.conn.close()
        except Exception:
            pass

    # ---------------------------- settings ----------------------------
    def get_setting(self, key: str, default=None):
        row = self.conn.execute("SELECT value FROM settings WHERE key = ?", (key,)).fetchone()
        return row["value"] if row is not None else default

    def set_setting(self, key: str, value) -> None:
        self.conn.execute(
            "INSERT OR REPLACE INTO settings(key, value) VALUES(?, ?)",
            (key, str(value)),
        )
        self.conn.commit()

    def get_int(self, key: str, default: int) -> int:
        try:
            return int(float(self.get_setting(key, default)))
        except (TypeError, ValueError):
            return default

    def get_bool(self, key: str, default: bool = False) -> bool:
        value = self.get_setting(key, "1" if default else "0")
        return str(value).strip().lower() in ("1", "true", "yes", "on")

    # ---------------------------- medicines ----------------------------
    def medicines(self, include_archived: bool = False):
        sql = "SELECT * FROM medicines"
        if not include_archived:
            sql += " WHERE archived = 0"
        sql += " ORDER BY time, name"
        return self.conn.execute(sql).fetchall()

    def medicine(self, medicine_id: int):
        return self.conn.execute(
            "SELECT * FROM medicines WHERE id = ?", (medicine_id,)
        ).fetchone()

    def add_medicine(self, data: dict) -> int:
        cursor = self.conn.execute(
            """INSERT INTO medicines
               (name, time, quantity, unit, food_rule, photo, note, active, archived, created_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, 1, 0, ?)""",
            (
                data["name"],
                data["time"],
                data["quantity"],
                data["unit"],
                data["food_rule"],
                data.get("photo"),
                data.get("note", ""),
                dt.datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
            ),
        )
        self.conn.commit()
        return int(cursor.lastrowid)

    def update_medicine(self, medicine_id: int, data: dict) -> None:
        self.conn.execute(
            """UPDATE medicines
               SET name = ?, time = ?, quantity = ?, unit = ?, food_rule = ?, photo = ?, note = ?
               WHERE id = ?""",
            (
                data["name"],
                data["time"],
                data["quantity"],
                data["unit"],
                data["food_rule"],
                data.get("photo"),
                data.get("note", ""),
                medicine_id,
            ),
        )
        # Rebuild not-yet-taken doses from today so the new time/quantity applies.
        today = dt.date.today().strftime("%Y-%m-%d 00:00")
        self.conn.execute(
            "DELETE FROM doses WHERE medicine_id = ? AND status = 'pending' AND due >= ?",
            (medicine_id, today),
        )
        self.conn.commit()

    def archive_medicine(self, medicine_id: int) -> None:
        self.conn.execute("UPDATE medicines SET archived = 1 WHERE id = ?", (medicine_id,))
        self.conn.execute(
            "DELETE FROM doses WHERE medicine_id = ? AND status = 'pending' AND due >= ?",
            (medicine_id, dt.datetime.now().strftime("%Y-%m-%d %H:%M")),
        )
        self.conn.commit()

    def set_active(self, medicine_id: int, active: bool) -> None:
        self.conn.execute(
            "UPDATE medicines SET active = ? WHERE id = ?",
            (1 if active else 0, medicine_id),
        )
        if not active:
            self.conn.execute(
                "DELETE FROM doses WHERE medicine_id = ? AND status = 'pending' AND due >= ?",
                (medicine_id, dt.datetime.now().strftime("%Y-%m-%d %H:%M")),
            )
        self.conn.commit()

    # ---------------------------- doses ----------------------------
    def ensure_doses(self, start_day: dt.date, end_day: dt.date) -> int:
        medicines = self.conn.execute(
            "SELECT id, time, quantity FROM medicines WHERE active = 1 AND archived = 0"
        ).fetchall()
        if not medicines:
            return 0
        rows = []
        day = start_day
        while day <= end_day:
            day_str = day.strftime("%Y-%m-%d")
            for med in medicines:
                rows.append((med["id"], f"{day_str} {med['time']}", med["quantity"]))
            day += dt.timedelta(days=1)
        cursor = self.conn.executemany(
            "INSERT OR IGNORE INTO doses(medicine_id, due, status, qty) VALUES (?, ?, 'pending', ?)",
            rows,
        )
        self.conn.commit()
        return cursor.rowcount

    def day_doses(self, day: dt.date):
        return self.conn.execute(
            JOIN_SQL + " WHERE substr(d.due, 1, 10) = ? ORDER BY d.due, m.name",
            (day.strftime("%Y-%m-%d"),),
        ).fetchall()

    def counts_for(self, day: dt.date) -> dict:
        rows = self.conn.execute(
            "SELECT status, COUNT(*) AS c FROM doses WHERE substr(due, 1, 10) = ? GROUP BY status",
            (day.strftime("%Y-%m-%d"),),
        ).fetchall()
        return {row["status"]: row["c"] for row in rows}

    def dose(self, dose_id: int):
        return self.conn.execute(JOIN_SQL + " WHERE d.id = ?", (dose_id,)).fetchone()

    def next_dose(self):
        """Earliest pending dose (overdue or upcoming)."""
        return self.conn.execute(
            JOIN_SQL
            + """ WHERE d.status = 'pending'
                  ORDER BY COALESCE(d.snooze_until, d.due) LIMIT 1"""
        ).fetchone()

    def next_for(self, medicine_id: int):
        return self.conn.execute(
            JOIN_SQL
            + """ WHERE d.medicine_id = ? AND d.status = 'pending'
                  ORDER BY COALESCE(d.snooze_until, d.due) LIMIT 1""",
            (medicine_id,),
        ).fetchone()

    def due_now(self, grace_minutes: int):
        now = dt.datetime.now().strftime("%Y-%m-%d %H:%M")
        low = (dt.datetime.now() - dt.timedelta(minutes=grace_minutes)).strftime("%Y-%m-%d %H:%M")
        return self.conn.execute(
            JOIN_SQL
            + """ WHERE d.status = 'pending'
                  AND COALESCE(d.snooze_until, d.due) <= ?
                  AND COALESCE(d.snooze_until, d.due) >= ?
                  ORDER BY COALESCE(d.snooze_until, d.due)""",
            (now, low),
        ).fetchall()

    def expire_overdue(self, grace_minutes: int) -> int:
        cutoff = (dt.datetime.now() - dt.timedelta(minutes=grace_minutes)).strftime("%Y-%m-%d %H:%M")
        cursor = self.conn.execute(
            """UPDATE doses SET status = 'missed'
               WHERE status = 'pending' AND COALESCE(snooze_until, due) < ?""",
            (cutoff,),
        )
        self.conn.commit()
        return cursor.rowcount

    def mark_taken(self, dose_id: int) -> None:
        taken_at = dt.datetime.now().strftime("%Y-%m-%d %H:%M")
        self.conn.execute(
            "UPDATE doses SET status = 'taken', taken_at = ?, snooze_until = NULL WHERE id = ?",
            (taken_at, dose_id),
        )
        self.conn.commit()

    def mark_skipped(self, dose_id: int) -> None:
        self.conn.execute(
            "UPDATE doses SET status = 'skipped', snooze_until = NULL WHERE id = ?",
            (dose_id,),
        )
        self.conn.commit()

    def snooze(self, dose_id: int, minutes: int) -> str:
        until = (dt.datetime.now() + dt.timedelta(minutes=minutes)).strftime("%Y-%m-%d %H:%M")
        self.conn.execute(
            "UPDATE doses SET snooze_until = ? WHERE id = ?", (until, dose_id)
        )
        self.conn.commit()
        return until

    # ---------------------------- history and log ----------------------------
    def history(self, start=None, end=None, statuses=None, medicine_id=None, search=None):
        sql = JOIN_SQL + " WHERE 1 = 1"
        params = []
        if start:
            sql += " AND d.due >= ?"
            params.append(start)
        if end:
            sql += " AND d.due < ?"
            params.append(end)
        if statuses:
            placeholders = ",".join("?" for _ in statuses)
            sql += f" AND d.status IN ({placeholders})"
            params.extend(statuses)
        if medicine_id:
            sql += " AND d.medicine_id = ?"
            params.append(medicine_id)
        if search:
            sql += " AND (m.name LIKE ? OR m.note LIKE ?)"
            like = f"%{search}%"
            params.extend([like, like])
        sql += " ORDER BY d.due DESC"
        return self.conn.execute(sql, params).fetchall()

    def log(self, actor: str, action: str, detail: str = "") -> None:
        self.conn.execute(
            "INSERT INTO activity(ts, actor, action, detail) VALUES (?, ?, ?, ?)",
            (dt.datetime.now().strftime("%Y-%m-%d %H:%M:%S"), actor, action, detail),
        )
        self.conn.commit()

    def activity(self, limit: int = 300):
        return self.conn.execute(
            "SELECT * FROM activity ORDER BY id DESC LIMIT ?", (limit,)
        ).fetchall()

    def clear_all_data(self) -> None:
        self.conn.executescript(
            """
            DELETE FROM doses;
            DELETE FROM medicines;
            DELETE FROM activity;
            DELETE FROM sqlite_sequence WHERE name IN ('doses', 'medicines', 'activity');
            """
        )
        self.conn.commit()


# ---------------------------------------------------------------------------
#  Small reusable widgets
# ---------------------------------------------------------------------------
def status_palette(status: str, snoozed: bool = False, overdue: bool = False):
    """Return (text, text colour, background colour, stripe colour)."""
    if status == "taken":
        return ("Taken", C["ok"], C["ok_bg"], C["ok"])
    if status == "skipped":
        return ("Skipped", C["muted"], "#f1f5f9", C["muted"])
    if status == "missed":
        return ("Missed", C["bad"], C["bad_bg"], C["bad"])
    if snoozed:
        return ("Snoozed", C["info"], C["info_bg"], C["info"])
    if overdue:
        return ("Due now", C["warn"], C["warn_bg"], C["warn"])
    return ("Upcoming", C["info"], C["info_bg"], C["accent"])


class ScrollableFrame(tk.Frame):
    """A vertically scrollable container. Put your widgets inside .body."""

    def __init__(self, parent, bg: str = C["bg"]):
        super().__init__(parent, bg=bg)
        self.canvas = tk.Canvas(self, bg=bg, highlightthickness=0, bd=0)
        self.scrollbar = ttk.Scrollbar(self, orient="vertical", command=self.canvas.yview)
        self.canvas.configure(yscrollcommand=self.scrollbar.set)

        self.body = tk.Frame(self.canvas, bg=bg)
        self._window = self.canvas.create_window((0, 0), window=self.body, anchor="nw")

        self.canvas.pack(side="left", fill="both", expand=True)
        self.scrollbar.pack(side="right", fill="y")

        self.body.bind("<Configure>", self._on_body_configure)
        self.canvas.bind("<Configure>", self._on_canvas_configure)
        self.canvas.bind("<Enter>", self._bind_wheel)
        self.canvas.bind("<Leave>", self._unbind_wheel)

    def _on_body_configure(self, _event=None):
        self.canvas.configure(scrollregion=self.canvas.bbox("all"))

    def _on_canvas_configure(self, event):
        self.canvas.itemconfigure(self._window, width=event.width)

    def _bind_wheel(self, _event=None):
        self.canvas.bind_all("<MouseWheel>", self._on_wheel)

    def _unbind_wheel(self, _event=None):
        self.canvas.unbind_all("<MouseWheel>")

    def _on_wheel(self, event):
        if self.canvas.winfo_exists():
            self.canvas.yview_scroll(int(-event.delta / 120), "units")

    def scroll_to_top(self):
        self.canvas.yview_moveto(0)


class PinDialog(tk.Toplevel):
    """Modal dialog that asks for the family PIN."""

    def __init__(self, parent, title: str, prompt: str):
        super().__init__(parent)
        self.result = None
        self.configure(bg=C["card"])
        self.resizable(False, False)
        self.title(title)
        self.transient(parent)
        self.protocol("WM_DELETE_WINDOW", self._cancel)

        wrap = tk.Frame(self, bg=C["card"])
        wrap.pack(fill="both", expand=True, padx=24, pady=20)

        tk.Label(
            wrap, text="Family control", font=font(15, "bold"), bg=C["card"], fg=C["ink"]
        ).pack(anchor="w")
        tk.Label(
            wrap,
            text=prompt,
            font=font(10),
            bg=C["card"],
            fg=C["muted"],
            wraplength=310,
            justify="left",
        ).pack(anchor="w", pady=(6, 14))

        self.entry = tk.Entry(
            wrap,
            show="\u25CF",
            font=font(22),
            justify="center",
            bg="white",
            fg=C["ink"],
            relief="flat",
            highlightthickness=2,
            highlightbackground=C["line"],
            highlightcolor=C["accent"],
        )
        self.entry.pack(fill="x", ipady=6)
        self.entry.focus_set()

        self.error = tk.Label(wrap, text="", font=font(9), bg=C["card"], fg=C["bad"])
        self.error.pack(anchor="w", pady=(4, 0))

        buttons = tk.Frame(wrap, bg=C["card"])
        buttons.pack(fill="x", pady=(12, 0))
        mk_button(buttons, "Unlock", self._ok, kind="primary", size=10).pack(side="right")
        mk_button(buttons, "Cancel", self._cancel, kind="ghost", size=10).pack(
            side="right", padx=(0, 8)
        )

        validate = (self.register(self._validate), "%P")
        self.entry.configure(validate="key", validatecommand=validate)
        self.bind("<Return>", lambda _e: self._ok())
        self.bind("<Escape>", lambda _e: self._cancel())

        self.grab_set()
        center_window(self, 360, 260)
        self.entry.focus_force()

    def _validate(self, proposed: str) -> bool:
        return proposed == "" or (proposed.isdigit() and len(proposed) <= 8)

    def _ok(self):
        value = self.entry.get().strip()
        if not value:
            self.error.configure(text="Please enter the PIN.")
            return
        self.result = value
        self.destroy()

    def _cancel(self):
        self.result = None
        self.destroy()

    @classmethod
    def ask(cls, parent, title: str, prompt: str):
        dialog = cls(parent, title, prompt)
        parent.wait_window(dialog)
        return dialog.result


class DoseDetail(tk.Toplevel):
    """Read-only details of one dose, used from the history page."""

    def __init__(self, parent, app, dose):
        super().__init__(parent)
        self.configure(bg=C["card"])
        self.resizable(False, False)
        self.title("Dose details")
        self.transient(parent)

        wrap = tk.Frame(self, bg=C["card"])
        wrap.pack(fill="both", expand=True, padx=24, pady=20)

        _text, colour, _bg, _stripe = status_palette(dose["status"])
        tk.Label(
            wrap,
            text=dose["name"],
            font=font(19, "bold"),
            bg=C["card"],
            fg=C["ink"],
            wraplength=370,
            justify="left",
        ).pack(anchor="w")
        chip(wrap, STATUS_TEXT.get(dose["status"], dose["status"].title()), colour, C["bg"]).pack(
            anchor="w", pady=(6, 12)
        )

        photo = app.photo_pixmap(dose["photo"], (300, 180))
        if photo:
            tk.Label(wrap, image=photo, bg=C["card"]).pack(pady=(0, 14))

        info = [
            ("Scheduled for", due_label(dose["due"])),
            ("Quantity", f"{fmt_qty(dose['qty'] or 1)} {dose['unit']}"),
            ("Food", FOOD_LABEL.get(dose["food_rule"], "No food rule")),
            ("Status", STATUS_TEXT.get(dose["status"], dose["status"].title())),
            (
                "Taken at",
                due_label(dose["taken_at"]) if dose["taken_at"] else "Not taken yet",
            ),
        ]
        if dose["note"]:
            info.append(("Note", dose["note"]))

        for label, value in info:
            row = tk.Frame(wrap, bg=C["card"])
            row.pack(fill="x", pady=3)
            tk.Label(
                row,
                text=label,
                font=font(9, "bold"),
                bg=C["card"],
                fg=C["muted"],
                width=13,
                anchor="w",
            ).pack(side="left", anchor="n")
            tk.Label(
                row,
                text=value,
                font=font(10),
                bg=C["card"],
                fg=C["ink"],
                wraplength=285,
                justify="left",
                anchor="w",
            ).pack(side="left", fill="x", expand=True, anchor="n")

        mk_button(wrap, "Close", self.destroy, kind="secondary", size=10).pack(
            anchor="e", pady=(16, 0)
        )

        self.grab_set()
        center_window(self, 430, 620 if photo else 420)
        self.focus_force()


# ---------------------------------------------------------------------------
#  Add / edit wizard - the five steps, in the required order
# ---------------------------------------------------------------------------
class MedicineWizard(tk.Toplevel):
    STEPS = ["Medicine", "Time", "Quantity", "Food", "Photo"]

    def __init__(self, app, medicine=None, on_saved=None):
        super().__init__(app)
        self.app = app
        self.db = app.db
        self.medicine = medicine
        self.on_saved = on_saved
        self.step = 0
        self.time_preview = None
        self.photo_preview = None
        self.step_marks = []
        self.photo_path = medicine["photo"] if medicine else None
        self.photo_src = None
        self.removed_photo = False

        time_str = medicine["time"] if medicine else "08:00"
        try:
            hour24, minute = (int(part) for part in time_str.split(":"))
        except (TypeError, ValueError):
            hour24, minute = 8, 0

        self.vars = {
            "name": tk.StringVar(value=medicine["name"] if medicine else ""),
            "note": tk.StringVar(value=(medicine["note"] or "") if medicine else ""),
            "hour": tk.StringVar(value=str(hour24 % 12 or 12)),
            "minute": tk.StringVar(value=f"{minute:02d}"),
            "ampm": tk.StringVar(value="AM" if hour24 < 12 else "PM"),
            "qty": tk.StringVar(value=fmt_qty(medicine["quantity"]) if medicine else "1"),
            "unit": tk.StringVar(value=medicine["unit"] if medicine else "tablet"),
            "food": tk.StringVar(value=medicine["food_rule"] if medicine else "before"),
        }

        self.title("Edit medicine" if medicine else "Add medicine")
        self.configure(bg=C["bg"])
        self.resizable(False, False)
        self.transient(app)
        self.protocol("WM_DELETE_WINDOW", self.destroy)

        self._build_shell()
        self._render_step()

        for key in ("hour", "minute", "ampm"):
            self.vars[key].trace_add("write", lambda *_a: self._update_time_preview())

        self.bind("<Escape>", lambda _e: self.destroy())
        self.bind("<Return>", lambda _e: self.next())
        self.grab_set()
        center_window(self, 660, 710)
        self.focus_force()

    # ------------------------------ shell ------------------------------
    def _build_shell(self):
        head = tk.Frame(self, bg=C["card"], highlightbackground=C["line"], highlightthickness=1)
        head.pack(fill="x")

        head_row = tk.Frame(head, bg=C["card"])
        head_row.pack(fill="x", padx=24, pady=(16, 0))
        self.title_label = tk.Label(
            head_row,
            text="Add a medicine" if not self.medicine else "Edit medicine",
            font=font(17, "bold"),
            bg=C["card"],
            fg=C["ink"],
        )
        self.title_label.pack(side="left")
        self.step_count = tk.Label(
            head_row, text="Step 1 of 5", font=font(10), bg=C["card"], fg=C["muted"]
        )
        self.step_count.pack(side="right")

        steps_row = tk.Frame(head, bg=C["card"])
        steps_row.pack(fill="x", padx=24, pady=(12, 16))
        for index, name in enumerate(self.STEPS):
            block = tk.Frame(steps_row, bg=C["card"])
            block.pack(side="left", padx=(0, 20))
            number = tk.Label(
                block, text=str(index + 1), font=font(9, "bold"), width=2,
                bg=C["line"], fg=C["muted"],
            )
            number.pack(side="left")
            label = tk.Label(
                block, text=name, font=font(9), bg=C["card"], fg=C["muted"]
            )
            label.pack(side="left", padx=(5, 0))
            self.step_marks.append((number, label))

        self.body = tk.Frame(self, bg=C["bg"])
        self.body.pack(fill="both", expand=True, padx=28, pady=(20, 0))

        self.error = tk.Label(
            self, text="", font=font(10, "bold"), bg=C["bg"], fg=C["bad"], wraplength=600
        )
        self.error.pack(fill="x", padx=28, pady=(4, 0))

        footer = tk.Frame(self, bg=C["bg"])
        footer.pack(fill="x", padx=28, pady=(10, 20))
        mk_button(footer, "Cancel", self.destroy, kind="ghost", size=10).pack(side="left")
        self.next_btn = mk_button(footer, "Next", self.next, kind="primary", size=11)
        self.next_btn.pack(side="right")
        self.back_btn = mk_button(footer, "Back", self.back, kind="secondary", size=10)
        self.back_btn.pack(side="right", padx=(0, 8))

    # ------------------------------ navigation ------------------------------
    def next(self):
        if self.step < 4:
            if self._validate(self.step):
                self.step += 1
                self._render_step()
        else:
            self._save()

    def back(self):
        if self.step > 0:
            self.step -= 1
            self._render_step()

    def _validate(self, step: int) -> bool:
        self.error.configure(text="")
        if step == 0:
            if not self.vars["name"].get().strip():
                self.error.configure(text="Please write the name of the medicine.")
                return False
        elif step == 1:
            try:
                hour = int(self.vars["hour"].get())
                minute = int(self.vars["minute"].get())
            except ValueError:
                self.error.configure(text="Please choose a valid time.")
                return False
            if not (1 <= hour <= 12 and 0 <= minute <= 59):
                self.error.configure(text="Please choose a valid time.")
                return False
        elif step == 2:
            try:
                qty = float(self.vars["qty"].get())
            except ValueError:
                self.error.configure(text="Please enter the quantity as a number.")
                return False
            if qty <= 0 or qty > 1000:
                self.error.configure(text="The quantity must be greater than 0.")
                return False
        elif step == 3:
            if self.vars["food"].get() not in FOOD_LABEL:
                self.error.configure(text="Please choose before food, with food or after food.")
                return False
        return True

    def _safe_time24(self) -> str:
        try:
            hour = int(self.vars["hour"].get()) % 12
            minute = int(self.vars["minute"].get())
        except ValueError:
            return "--:--"
        if not 0 <= minute <= 59:
            return "--:--"
        if self.vars["ampm"].get() == "PM":
            hour += 12
        return f"{hour:02d}:{minute:02d}"

    def _render_step(self):
        clear_children(self.body)
        self.error.configure(text="")
        self.time_preview = None
        self.photo_preview = None
        self.step_count.configure(text=f"Step {self.step + 1} of 5")
        self.back_btn.configure(state="normal" if self.step > 0 else "disabled")
        if self.step == 4:
            self.next_btn.configure(text="Save medicine")
        else:
            self.next_btn.configure(text=f"Next: {self.STEPS[self.step + 1]}")

        for index, (number, label) in enumerate(self.step_marks):
            if index < self.step:
                number.configure(bg=C["ok"], fg="white")
                label.configure(fg=C["muted"])
            elif index == self.step:
                number.configure(bg=C["accent"], fg="white")
                label.configure(fg=C["ink"], font=font(9, "bold"))
            else:
                number.configure(bg=C["line"], fg=C["muted"])
                label.configure(fg=C["muted"], font=font(9))

        [self._step_name, self._step_time, self._step_qty, self._step_food, self._step_photo][
            self.step
        ]()

    # ------------------------------ step 1: name ------------------------------
    def _step_name(self):
        tk.Label(
            self.body, text="What is the medicine called?",
            font=font(16, "bold"), bg=C["bg"], fg=C["ink"],
        ).pack(anchor="w")
        tk.Label(
            self.body, text="Write it exactly as it appears on the box or prescription.",
            font=font(10), bg=C["bg"], fg=C["muted"],
        ).pack(anchor="w", pady=(2, 14))

        entry = tk.Entry(
            self.body, textvariable=self.vars["name"], font=font(16), bg="white", fg=C["ink"],
            relief="flat", highlightthickness=2, highlightbackground=C["line"],
            highlightcolor=C["accent"],
        )
        entry.pack(fill="x", ipady=8)
        entry.focus_set()

        tk.Label(
            self.body, text="Optional note (for example: for blood pressure)",
            font=font(9), bg=C["bg"], fg=C["muted"],
        ).pack(anchor="w", pady=(16, 4))
        tk.Entry(
            self.body, textvariable=self.vars["note"], font=font(11), bg="white", fg=C["ink"],
            relief="flat", highlightthickness=1, highlightbackground=C["line"],
            highlightcolor=C["accent"],
        ).pack(fill="x", ipady=6)

        tk.Label(
            self.body,
            text="Tip: if you cannot read the name, the next steps let you add a photo "
                 "so the right box is easy to recognise.",
            font=font(9), bg=C["bg"], fg=C["muted"], wraplength=580, justify="left",
        ).pack(anchor="w", pady=(18, 0))

    # ------------------------------ step 2: time ------------------------------
    def _step_time(self):
        tk.Label(
            self.body, text="What time should we remind you?",
            font=font(16, "bold"), bg=C["bg"], fg=C["ink"],
        ).pack(anchor="w")
        tk.Label(
            self.body, text="The alarm rings every day at this time.",
            font=font(10), bg=C["bg"], fg=C["muted"],
        ).pack(anchor="w", pady=(2, 16))

        clock_row = tk.Frame(self.body, bg=C["bg"])
        clock_row.pack(anchor="w")

        spin_kw = dict(
            font=font(22, "bold"), justify="center", width=4, bg="white", fg=C["ink"],
            relief="flat", highlightthickness=2, highlightbackground=C["line"],
            highlightcolor=C["accent"], buttonbackground=C["bg"],
        )
        tk.Spinbox(
            clock_row, from_=1, to=12, wrap=True, textvariable=self.vars["hour"], **spin_kw
        ).pack(side="left", ipady=4)
        tk.Label(clock_row, text=":", font=font(22, "bold"), bg=C["bg"], fg=C["ink"]).pack(
            side="left", padx=6
        )
        tk.Spinbox(
            clock_row, from_=0, to=59, wrap=True, textvariable=self.vars["minute"], **spin_kw
        ).pack(side="left", ipady=4)
        ttk.Combobox(
            clock_row, textvariable=self.vars["ampm"], values=["AM", "PM"],
            state="readonly", width=5, font=font(14),
        ).pack(side="left", padx=(12, 0), ipady=4)

        self.time_preview = tk.Label(
            self.body, text="", font=font(12, "bold"), bg=C["bg"], fg=C["accent"]
        )
        self.time_preview.pack(anchor="w", pady=(16, 4))
        self._update_time_preview()

        tk.Label(
            self.body, text="Quick choices", font=font(9, "bold"), bg=C["bg"], fg=C["muted"]
        ).pack(anchor="w", pady=(14, 6))
        presets = tk.Frame(self.body, bg=C["bg"])
        presets.pack(anchor="w")
        for label, hour, minute, ampm in (
            ("Morning 8:00", "8", "00", "AM"),
            ("Noon 1:00", "1", "00", "PM"),
            ("Evening 7:00", "7", "00", "PM"),
            ("Night 10:00", "10", "00", "PM"),
        ):
            mk_button(
                presets, label,
                lambda h=hour, m=minute, a=ampm: self._set_time(h, m, a),
                kind="secondary", size=9,
            ).pack(side="left", padx=(0, 8))

    def _set_time(self, hour: str, minute: str, ampm: str):
        self.vars["hour"].set(hour)
        self.vars["minute"].set(minute)
        self.vars["ampm"].set(ampm)
        self._update_time_preview()

    def _update_time_preview(self):
        if self.time_preview is None or not self.time_preview.winfo_exists():
            return
        time24 = self._safe_time24()
        if time24 == "--:--":
            self.time_preview.configure(text="Please choose a valid time.", fg=C["bad"])
        else:
            self.time_preview.configure(
                text=f"Reminder every day at {to12(time24)}", fg=C["accent"]
            )

    # ------------------------------ step 3: quantity ------------------------------
    def _step_qty(self):
        tk.Label(
            self.body, text="How much should be taken each time?",
            font=font(16, "bold"), bg=C["bg"], fg=C["ink"],
        ).pack(anchor="w")
        tk.Label(
            self.body, text="For example: 1 tablet, 2 capsules or 5 ml.",
            font=font(10), bg=C["bg"], fg=C["muted"],
        ).pack(anchor="w", pady=(2, 16))

        row = tk.Frame(self.body, bg=C["bg"])
        row.pack(anchor="w")
        tk.Spinbox(
            row, from_=0.5, to=1000, increment=0.5, textvariable=self.vars["qty"],
            font=font(22, "bold"), width=5, justify="center", bg="white", fg=C["ink"],
            relief="flat", highlightthickness=2, highlightbackground=C["line"],
            highlightcolor=C["accent"], buttonbackground=C["bg"],
        ).pack(side="left", ipady=4)
        ttk.Combobox(
            row, textvariable=self.vars["unit"], values=UNITS, state="readonly",
            width=12, font=font(12),
        ).pack(side="left", padx=(12, 0), ipady=4)

        tk.Label(
            self.body,
            text="This quantity is shown on the alarm and saved in the history each time "
                 "the dose is marked as taken.",
            font=font(9), bg=C["bg"], fg=C["muted"], wraplength=560, justify="left",
        ).pack(anchor="w", pady=(18, 0))

    # ------------------------------ step 4: food ------------------------------
    def _step_food(self):
        tk.Label(
            self.body, text="Should it be taken with food?",
            font=font(16, "bold"), bg=C["bg"], fg=C["ink"],
        ).pack(anchor="w")
        tk.Label(
            self.body, text="Choose the instruction written on the medicine.",
            font=font(10), bg=C["bg"], fg=C["muted"],
        ).pack(anchor="w", pady=(2, 14))

        for key, label, description in FOOD_OPTIONS:
            row = card(self.body)
            row.pack(fill="x", pady=(0, 8))
            inner = tk.Frame(row, bg=C["card"])
            inner.pack(fill="x", padx=14, pady=10)
            radio = tk.Radiobutton(
                inner, text=label, variable=self.vars["food"], value=key,
                font=font(12, "bold"), bg=C["card"], fg=C["ink"],
                activebackground=C["card"], activeforeground=C["ink"],
                selectcolor="white", anchor="w", cursor="hand2",
            )
            radio.pack(anchor="w")
            tk.Label(
                inner, text=description, font=font(9), bg=C["card"], fg=C["muted"]
            ).pack(anchor="w", padx=24)
            for widget in (inner, row):
                widget.bind("<Button-1>", lambda _e, k=key: self.vars["food"].set(k))

    # ------------------------------ step 5: photo ------------------------------
    def _step_photo(self):
        tk.Label(
            self.body, text="Add a photo of the medicine (optional)",
            font=font(16, "bold"), bg=C["bg"], fg=C["ink"],
        ).pack(anchor="w")
        tk.Label(
            self.body,
            text="A photo helps when reading the name is difficult. It appears on the alarm.",
            font=font(10), bg=C["bg"], fg=C["muted"],
        ).pack(anchor="w", pady=(2, 10))

        self.photo_preview = tk.Frame(
            self.body, bg=C["bg"], width=320, height=205,
            highlightbackground=C["line"], highlightthickness=1,
        )
        self.photo_preview.pack(pady=(0, 10))
        self.photo_preview.pack_propagate(False)
        self._render_photo_preview()

        buttons = tk.Frame(self.body, bg=C["bg"])
        buttons.pack()
        mk_button(buttons, "Choose photo...", self._choose_photo, kind="secondary", size=10).pack(
            side="left", padx=(0, 8)
        )
        mk_button(buttons, "Remove", self._remove_photo, kind="ghost", size=10).pack(side="left")

        time24 = self._safe_time24()
        summary = (
            f"{self.vars['name'].get().strip() or 'Medicine'}  \u00b7  "
            f"{to12(time24) if time24 != '--:--' else 'no time'}  \u00b7  "
            f"{self.vars['qty'].get()} {self.vars['unit'].get()}  \u00b7  "
            f"{FOOD_SHORT.get(self.vars['food'].get(), '')}"
        )
        tk.Label(
            self.body, text=summary, font=font(9), bg=C["bg"], fg=C["muted"],
            wraplength=560, justify="center",
        ).pack(pady=(12, 0))

    def _render_photo_preview(self):
        if self.photo_preview is None or not self.photo_preview.winfo_exists():
            return
        clear_children(self.photo_preview)
        path = self.photo_src or self.photo_path
        image = self.app.photo_pixmap(path, (300, 175))
        if image:
            tk.Label(self.photo_preview, image=image, bg=C["bg"]).pack(expand=True)
        else:
            tk.Label(
                self.photo_preview, text="\U0001F4F7", font=font(30), bg=C["bg"]
            ).pack(pady=(34, 0))
            tk.Label(
                self.photo_preview, text="No photo chosen yet", font=font(9),
                bg=C["bg"], fg=C["muted"],
            ).pack()
        if path:
            tk.Label(
                self.photo_preview, text=os.path.basename(path), font=font(8),
                bg=C["bg"], fg=C["muted"],
            ).pack(side="bottom", pady=(0, 5))

    def _choose_photo(self):
        path = filedialog.askopenfilename(
            parent=self,
            title="Choose a photo of the medicine",
            filetypes=[
                ("Images", "*.png *.jpg *.jpeg *.gif *.bmp *.webp"),
                ("All files", "*.*"),
            ],
        )
        if path:
            self.photo_src = path
            self.removed_photo = False
            self._render_photo_preview()

    def _remove_photo(self):
        self.photo_src = None
        self.photo_path = None
        self.removed_photo = True
        self._render_photo_preview()

    # ------------------------------ save ------------------------------
    def _copy_photo(self, source: str) -> str:
        extension = os.path.splitext(source)[1].lower() or ".png"
        destination = os.path.join(PHOTO_DIR, f"medicine_{uuid.uuid4().hex}{extension}")
        shutil.copy2(source, destination)
        return destination

    def _save(self):
        for index in range(4):
            if not self._validate(index):
                self.step = index
                self._render_step()
                return

        photo = self.photo_path
        if self.photo_src:
            try:
                photo = self._copy_photo(self.photo_src)
            except Exception as exc:
                messagebox.showerror("Photo", f"The photo could not be copied:\n{exc}", parent=self)
                return
        elif self.removed_photo:
            photo = None

        data = {
            "name": self.vars["name"].get().strip(),
            "time": self._safe_time24(),
            "quantity": float(self.vars["qty"].get()),
            "unit": self.vars["unit"].get(),
            "food_rule": self.vars["food"].get(),
            "photo": photo,
            "note": self.vars["note"].get().strip(),
        }

        try:
            if self.medicine:
                self.db.update_medicine(self.medicine["id"], data)
                self.db.log(
                    self.app.actor(),
                    "Medicine edited",
                    f"{data['name']} - {to12(data['time'])}",
                )
            else:
                self.db.add_medicine(data)
                self.db.log(
                    self.app.actor(),
                    "Medicine added",
                    f"{data['name']} - {to12(data['time'])}",
                )
        except Exception as exc:
            messagebox.showerror("Could not save", str(exc), parent=self)
            return

        self.db.ensure_doses(dt.date.today(), dt.date.today() + dt.timedelta(days=2))
        self.app.refresh_all_pages()
        if self.on_saved:
            self.on_saved()
        self.app.toast("Medicine saved")
        self.destroy()


# ---------------------------------------------------------------------------
#  Alarm: sound + pop-up
# ---------------------------------------------------------------------------
class AlarmSound:
    """Repeating alarm sound on a background thread (stops immediately when asked)."""

    def __init__(self, pattern: str = "chime"):
        self.pattern = pattern
        self._stop = threading.Event()
        self._thread = threading.Thread(target=self._run, daemon=True)

    def start(self):
        if self.pattern != "off" and not self._thread.is_alive():
            self._thread.start()

    def stop(self):
        self._stop.set()

    def _run(self):
        while not self._stop.is_set():
            self._play_once()
            self._stop.wait(1.6)

    def _play_once(self):
        try:
            if winsound is not None:
                if self.pattern == "beep":
                    winsound.Beep(880, 350)
                else:
                    for frequency, duration in ((1047, 150), (1319, 150), (1568, 260)):
                        if self._stop.is_set():
                            return
                        winsound.Beep(frequency, duration)
            else:
                sys.stdout.write("\a")
                sys.stdout.flush()
        except Exception:
            pass


class AlarmWindow(tk.Toplevel):
    """Big, simple reminder window. Closing it is treated as 'snooze'."""

    def __init__(self, app, dose):
        super().__init__(app)
        self.app = app
        self.dose = dose
        self._after_ids = []
        self._flash_on = False
        self._closed = False

        self.title("Medicine reminder - Care Clock")
        self.configure(bg=C["card"])
        self.resizable(False, False)
        self.transient(app)
        self.protocol("WM_DELETE_WINDOW", self._close_as_snooze)

        header = tk.Frame(self, bg=C["bad"])
        header.pack(fill="x")
        header_row = tk.Frame(header, bg=C["bad"])
        header_row.pack(fill="x", padx=22, pady=14)
        head_label = tk.Label(
            header_row,
            text="TIME FOR MEDICINE",
            font=font(13, "bold"),
            fg="white",
            bg=C["bad"],
        )
        head_label.pack(side="left")
        head_time = tk.Label(
            header_row,
            text=to12(dose["med_time"]),
            font=font(13, "bold"),
            fg="white",
            bg=C["bad"],
        )
        head_time.pack(side="right")
        self._flash_widgets = [header, header_row, head_label, head_time]

        body = tk.Frame(self, bg=C["card"])
        body.pack(fill="both", expand=True, padx=24, pady=(18, 18))

        photo = app.photo_pixmap(dose["photo"], (300, 160))
        if photo:
            tk.Label(body, image=photo, bg=C["card"]).pack(pady=(0, 12))
        else:
            placeholder = tk.Frame(body, bg=C["info_bg"], height=92)
            placeholder.pack(fill="x", pady=(0, 12))
            placeholder.pack_propagate(False)
            tk.Label(
                placeholder,
                text="\U0001F48A",
                font=font(34),
                bg=C["info_bg"],
                fg=C["accent"],
            ).pack(expand=True)

        tk.Label(
            body,
            text=dose["name"],
            font=font(23, "bold"),
            bg=C["card"],
            fg=C["ink"],
            wraplength=420,
            justify="center",
        ).pack()
        tk.Label(
            body,
            text=f"{fmt_qty(dose['qty'] or 1)} {dose['unit']}  \u00b7  "
            f"{FOOD_LABEL.get(dose['food_rule'], 'No food rule')}",
            font=font(12),
            bg=C["card"],
            fg=C["ink"],
        ).pack(pady=(6, 2))

        if dose["snooze_until"]:
            due_text = f"Snoozed until {to12(dose['snooze_until'][11:16])}"
        else:
            due_text = f"Scheduled for {due_label(dose['due'])}"
        tk.Label(body, text=due_text, font=font(9), bg=C["card"], fg=C["muted"]).pack()

        if dose["note"]:
            tk.Label(
                body,
                text=dose["note"],
                font=font(9, "italic"),
                bg=C["card"],
                fg=C["muted"],
                wraplength=400,
            ).pack(pady=(6, 0))

        snooze_minutes = app.db.get_int("snooze_minutes", 10)
        mk_button(
            body, "\u2713  I took the medicine", self._taken, kind="success", size=14
        ).pack(fill="x", pady=(16, 8))
        mk_button(
            body,
            f"Remind me again in {snooze_minutes} minutes",
            self._snooze,
            kind="secondary",
            size=11,
        ).pack(fill="x", pady=(0, 6))
        mk_button(
            body, "Skip this dose", self._skip, kind="cardghost", size=10
        ).pack(fill="x")
        tk.Label(
            body,
            text="Closing this window will remind you again later.",
            font=font(8),
            bg=C["card"],
            fg=C["muted"],
        ).pack(pady=(6, 0))

        try:
            self.grab_set()
        except tk.TclError:
            pass
        center_window(self, 500, 680 if photo else 640)
        self.lift()
        self.attributes("-topmost", True)
        self.focus_force()
        self.after(200, self.focus_force)
        app.start_alarm_sound()
        self._flash()

    def _flash(self):
        if self._closed:
            return
        self._flash_on = not self._flash_on
        colour = "#d97706" if self._flash_on else C["bad"]
        for widget in self._flash_widgets:
            try:
                widget.configure(bg=colour)
            except tk.TclError:
                pass
        self._after_ids.append(self.after(650, self._flash))

    def _taken(self):
        self.app.dose_taken(self.dose["id"])
        self._close()

    def _snooze(self):
        minutes = self.app.db.get_int("snooze_minutes", 10)
        until = self.app.db.snooze(self.dose["id"], minutes)
        self.app.db.log(
            self.app.actor(),
            "Dose snoozed",
            f"{self.dose['name']} until {to12(until[11:16])}",
        )
        self.app.refresh_all_pages()
        self.app.toast(f"Reminder moved to {to12(until[11:16])}")
        self._close()

    def _skip(self):
        self.app.dose_skipped(self.dose["id"], confirm=False)
        self._close()

    def _close_as_snooze(self):
        self._snooze()

    def _close(self):
        if self._closed:
            return
        self._closed = True
        for after_id in self._after_ids:
            try:
                self.after_cancel(after_id)
            except tk.TclError:
                pass
        self.app.stop_alarm_sound()
        self.app._alarm_win = None
        try:
            self.grab_release()
        except tk.TclError:
            pass
        self.destroy()
        self.app.after(800, self.app.check_alarm)


# ---------------------------------------------------------------------------
#  Home dashboard
# ---------------------------------------------------------------------------
class HomePage(tk.Frame):
    def __init__(self, parent, app):
        super().__init__(parent, bg=C["bg"])
        self.app = app
        self._rows_signature = None
        self._next_row = None
        self._next_target = None

        inner = tk.Frame(self, bg=C["bg"])
        inner.pack(fill="both", expand=True, padx=26, pady=20)

        header = tk.Frame(inner, bg=C["bg"])
        header.pack(fill="x", pady=(0, 14))
        left = tk.Frame(header, bg=C["bg"])
        left.pack(side="left")
        self.greeting_label = tk.Label(
            left, text="Hello", font=font(21, "bold"), bg=C["bg"], fg=C["ink"]
        )
        self.greeting_label.pack(anchor="w")
        tk.Label(
            left,
            text="Here is your medicine plan for today.",
            font=font(10),
            bg=C["bg"],
            fg=C["muted"],
        ).pack(anchor="w")

        top = tk.Frame(inner, bg=C["bg"])
        top.pack(fill="x")
        for column in range(3):
            top.columnconfigure(column, weight=1, uniform="top")
        top.rowconfigure(0, weight=1)

        clock_card = card(top)
        clock_card.grid(row=0, column=0, sticky="nsew", padx=(0, 8))
        tk.Label(
            clock_card, text="RIGHT NOW", font=font(9, "bold"), bg=C["card"], fg=C["muted"]
        ).pack(anchor="w", padx=18, pady=(14, 0))
        self.clock_label = tk.Label(
            clock_card, text="--:--", font=font(38, "bold"), bg=C["card"], fg=C["ink"]
        )
        self.clock_label.pack(anchor="w", padx=16)
        self.date_label = tk.Label(
            clock_card, text="", font=font(10), bg=C["card"], fg=C["muted"]
        )
        self.date_label.pack(anchor="w", padx=18, pady=(0, 14))

        next_card = card(top)
        next_card.grid(row=0, column=1, sticky="nsew", padx=8)
        tk.Label(
            next_card, text="NEXT DOSE", font=font(9, "bold"), bg=C["card"], fg=C["muted"]
        ).pack(anchor="w", padx=18, pady=(14, 0))
        self.next_name_label = tk.Label(
            next_card, text="-", font=font(17, "bold"), bg=C["card"], fg=C["ink"],
            anchor="w", wraplength=260,
        )
        self.next_name_label.pack(anchor="w", padx=18)
        self.next_meta_label = tk.Label(
            next_card, text="", font=font(10), bg=C["card"], fg=C["muted"],
            anchor="w", wraplength=260,
        )
        self.next_meta_label.pack(anchor="w", padx=18)
        next_bottom = tk.Frame(next_card, bg=C["card"])
        next_bottom.pack(fill="x", padx=18, pady=(8, 12))
        self.next_count_label = tk.Label(
            next_bottom, text="", font=font(10, "bold"), bg=C["card"], fg=C["accent"]
        )
        self.next_count_label.pack(side="left")
        self.take_button = mk_button(
            next_bottom, "Take now", self._take_next, kind="success", size=9
        )
        self.take_button.pack(side="right")

        progress_card = card(top)
        progress_card.grid(row=0, column=2, sticky="nsew", padx=(8, 0))
        tk.Label(
            progress_card, text="TODAY'S PROGRESS", font=font(9, "bold"),
            bg=C["card"], fg=C["muted"],
        ).pack(anchor="w", padx=18, pady=(14, 0))
        self.progress_label = tk.Label(
            progress_card, text="0 of 0", font=font(24, "bold"), bg=C["card"], fg=C["ink"]
        )
        self.progress_label.pack(anchor="w", padx=18)
        self.progress_bar = ttk.Progressbar(
            progress_card, style="Accent.Horizontal.TProgressbar", maximum=100, value=0
        )
        self.progress_bar.pack(fill="x", padx=18, pady=(6, 4))
        self.progress_sub = tk.Label(
            progress_card, text="doses taken today", font=font(9), bg=C["card"], fg=C["muted"]
        )
        self.progress_sub.pack(anchor="w", padx=18, pady=(0, 10))

        list_header = tk.Frame(inner, bg=C["bg"])
        list_header.pack(fill="x", pady=(18, 8))
        tk.Label(
            list_header, text="Today's medicines", font=font(14, "bold"), bg=C["bg"], fg=C["ink"]
        ).pack(side="left")
        self.doses_count_label = tk.Label(
            list_header, text="", font=font(9), bg=C["bg"], fg=C["muted"]
        )
        self.doses_count_label.pack(side="left", padx=(8, 0), pady=(4, 0))
        mk_button(
            list_header, "+ Add medicine", self.app.open_add_wizard, kind="secondary", size=9
        ).pack(side="right")

        self.scroll = ScrollableFrame(inner, bg=C["bg"])
        self.scroll.pack(fill="both", expand=True)

        self.tick(dt.datetime.now())

    def on_show(self):
        self.refresh_all(force=True)

    def tick(self, now: dt.datetime):
        self.clock_label.configure(text=now.strftime("%I:%M %p").lstrip("0"))
        self.date_label.configure(text=now.strftime("%A, %d %B %Y"))
        self.greeting_label.configure(text=greeting(now))
        if self._next_target is not None:
            text = countdown_text(self._next_target, now)
            colour = C["warn"] if text == "Due now" else C["accent"]
            self.next_count_label.configure(text=text, fg=colour)

    # ---------------------------- data ----------------------------
    def refresh_all(self, force: bool = False):
        self.refresh_summary()
        self.render_rows(force=force)

    def refresh_summary(self):
        today = dt.date.today()
        counts = self.app.db.counts_for(today)
        total = sum(counts.values())
        taken = counts.get("taken", 0)
        missed = counts.get("missed", 0)

        self.progress_label.configure(text=f"{taken} of {total}")
        self.progress_bar.configure(maximum=max(total, 1), value=taken)
        if missed:
            self.progress_sub.configure(text=f"doses taken  \u00b7  {missed} missed")
        else:
            self.progress_sub.configure(text="doses taken today")

        dose = self.app.db.next_dose()
        self._next_row = dose
        if dose is None:
            self._next_target = None
            self.next_name_label.configure(text="All done")
            self.next_meta_label.configure(text="No more doses scheduled.")
            self.next_count_label.configure(text="", fg=C["accent"])
            self.take_button.configure(state="disabled")
            return

        target = parse_dt(dose["snooze_until"] or dose["due"])
        self._next_target = target
        self.next_name_label.configure(text=dose["name"])
        self.next_meta_label.configure(
            text=f"{due_label(dose['due'])}  \u00b7  {fmt_qty(dose['qty'] or 1)} "
            f"{dose['unit']}  \u00b7  {FOOD_SHORT.get(dose['food_rule'], '')}"
        )
        if target is not None:
            text = countdown_text(target)
            self.next_count_label.configure(
                text=text, fg=C["warn"] if text == "Due now" else C["accent"]
            )
        if target is not None and target.date() <= dt.date.today():
            self.take_button.configure(state="normal")
        else:
            self.take_button.configure(state="disabled")

    def _take_next(self):
        if not self._next_row:
            return
        dose = self.app.db.dose(self._next_row["id"])
        if dose is not None and dose["status"] == "pending":
            self.app.dose_taken(dose["id"])

    def render_rows(self, force: bool = False):
        rows = self.app.db.day_doses(dt.date.today())
        signature = tuple(
            (row["id"], row["status"], row["snooze_until"], row["taken_at"]) for row in rows
        )
        if not force and signature == self._rows_signature:
            return
        self._rows_signature = signature

        body = self.scroll.body
        clear_children(body)
        self.scroll.scroll_to_top()

        counts = self.app.db.counts_for(dt.date.today())
        taken = counts.get("taken", 0)
        total = sum(counts.values())
        self.doses_count_label.configure(
            text=f"{total} dose" + ("s" if total != 1 else "") + f"  \u00b7  {taken} taken"
        )

        if not rows:
            self._empty_state(body)
            return

        now = dt.datetime.now()
        for row in rows:
            self._dose_row(body, row, now)

    def _empty_state(self, parent):
        box = card(parent)
        box.pack(fill="x", pady=2)
        inner = tk.Frame(box, bg=C["card"])
        inner.pack(padx=24, pady=30)
        tk.Label(inner, text="\U0001F48A", font=font(30), bg=C["card"]).pack()
        tk.Label(
            inner, text="No medicines for today yet", font=font(14, "bold"),
            bg=C["card"], fg=C["ink"],
        ).pack(pady=(6, 2))
        tk.Label(
            inner,
            text="Add your first medicine and Care Clock will remind you at the right time.",
            font=font(10), bg=C["card"], fg=C["muted"], wraplength=420, justify="center",
        ).pack()
        mk_button(
            inner, "+ Add your first medicine", self.app.open_add_wizard, kind="primary", size=10
        ).pack(pady=(14, 0))

    def _dose_row(self, parent, row, now: dt.datetime):
        snooze_until = parse_dt(row["snooze_until"])
        effective = snooze_until or parse_dt(row["due"]) or now
        snoozed = row["status"] == "pending" and snooze_until is not None and snooze_until > now
        overdue = row["status"] == "pending" and effective <= now
        text, fg, bg, stripe = status_palette(row["status"], snoozed=snoozed, overdue=overdue)
        if snoozed:
            text = f"Snoozed until {to12(row['snooze_until'][11:16])}"

        row_card = card(parent)
        row_card.pack(fill="x", pady=(0, 8))

        tk.Frame(row_card, bg=stripe, width=5).pack(side="left", fill="y")
        inner = tk.Frame(row_card, bg=C["card"])
        inner.pack(side="left", fill="both", expand=True, padx=14, pady=10)

        holder = tk.Frame(inner, bg=C["info_bg"], width=46, height=46)
        holder.pack(side="left", padx=(0, 12))
        holder.pack_propagate(False)
        image = self.app.photo_pixmap(row["photo"], (46, 46))
        if image:
            tk.Label(holder, image=image, bg=C["info_bg"]).pack(fill="both", expand=True)
        else:
            tk.Label(
                holder, text="\U0001F48A", font=font(17), bg=C["info_bg"], fg=C["accent"]
            ).pack(expand=True)

        text_block = tk.Frame(inner, bg=C["card"])
        text_block.pack(side="left", fill="x", expand=True)
        tk.Label(
            text_block, text=row["name"], font=font(13, "bold"), bg=C["card"],
            fg=C["ink"], anchor="w",
        ).pack(anchor="w")
        meta = (
            f"{fmt_qty(row['qty'] or 1)} {row['unit']}  \u00b7  "
            f"{FOOD_SHORT.get(row['food_rule'], 'No food rule')}"
        )
        tk.Label(
            text_block, text=meta, font=font(9), bg=C["card"], fg=C["muted"], anchor="w"
        ).pack(anchor="w")
        if row["note"]:
            tk.Label(
                text_block, text=row["note"], font=font(8, "italic"), bg=C["card"],
                fg=C["muted"], anchor="w",
            ).pack(anchor="w")

        right = tk.Frame(inner, bg=C["card"])
        right.pack(side="right")
        top_right = tk.Frame(right, bg=C["card"])
        top_right.pack(anchor="e")
        tk.Label(
            top_right, text=to12(row["med_time"]), font=font(13, "bold"),
            bg=C["card"], fg=C["ink"],
        ).pack(side="left", padx=(0, 8))
        chip(top_right, text, fg, bg).pack(side="left")

        actions = tk.Frame(right, bg=C["card"])
        actions.pack(anchor="e", pady=(5, 0))
        if row["status"] == "pending":
            mk_button(
                actions, "\u2713 Taken",
                lambda dose_id=row["id"]: self.app.dose_taken(dose_id),
                kind="success", size=9, padx=10, pady=4,
            ).pack(side="right")
            mk_button(
                actions, "Skip",
                lambda dose_id=row["id"]: self.app.dose_skipped(dose_id),
                kind="cardghost", size=9, padx=8, pady=4,
            ).pack(side="right", padx=(0, 4))
        elif row["status"] == "taken" and row["taken_at"]:
            tk.Label(
                actions,
                text=f"Taken at {to12(row['taken_at'][11:16])}",
                font=font(8), bg=C["card"], fg=C["ok"],
            ).pack(anchor="e")
        elif row["status"] == "missed":
            tk.Label(
                actions, text="Not taken", font=font(8), bg=C["card"], fg=C["bad"]
            ).pack(anchor="e")
        elif row["status"] == "skipped":
            tk.Label(
                actions, text="Skipped", font=font(8), bg=C["card"], fg=C["muted"]
            ).pack(anchor="e")


# ---------------------------------------------------------------------------
#  Medicines page
# ---------------------------------------------------------------------------
class MedicinesPage(tk.Frame):
    def __init__(self, parent, app):
        super().__init__(parent, bg=C["bg"])
        self.app = app

        inner = tk.Frame(self, bg=C["bg"])
        inner.pack(fill="both", expand=True, padx=26, pady=20)

        header = tk.Frame(inner, bg=C["bg"])
        header.pack(fill="x", pady=(0, 4))
        left = tk.Frame(header, bg=C["bg"])
        left.pack(side="left")
        tk.Label(
            left, text="Medicines", font=font(21, "bold"), bg=C["bg"], fg=C["ink"]
        ).pack(anchor="w")
        tk.Label(
            left,
            text="Each medicine reminds you once a day. Add it again for a second daily time.",
            font=font(10), bg=C["bg"], fg=C["muted"],
        ).pack(anchor="w")
        mk_button(
            header, "+ Add medicine", self.app.open_add_wizard, kind="primary", size=10
        ).pack(side="right", pady=(6, 0))

        tk.Frame(inner, bg=C["bg"], height=6).pack()

        self.scroll = ScrollableFrame(inner, bg=C["bg"])
        self.scroll.pack(fill="both", expand=True)

    def on_show(self):
        self.render()

    def render(self):
        body = self.scroll.body
        clear_children(body)
        self.scroll.scroll_to_top()
        medicines = self.app.db.medicines()

        if not medicines:
            box = card(body)
            box.pack(fill="x", pady=2)
            inner = tk.Frame(box, bg=C["card"])
            inner.pack(padx=24, pady=34)
            tk.Label(inner, text="\U0001F4CB", font=font(30), bg=C["card"]).pack()
            tk.Label(
                inner, text="No medicines added yet", font=font(14, "bold"),
                bg=C["card"], fg=C["ink"],
            ).pack(pady=(6, 2))
            tk.Label(
                inner,
                text="Add a medicine with its time, quantity, food rule and photo.",
                font=font(10), bg=C["card"], fg=C["muted"],
            ).pack()
            mk_button(
                inner, "+ Add medicine", self.app.open_add_wizard, kind="primary", size=10
            ).pack(pady=(14, 0))
            return

        for medicine in medicines:
            self._medicine_card(body, medicine)

    def _medicine_card(self, parent, medicine):
        box = card(parent)
        box.pack(fill="x", pady=(0, 10))
        row = tk.Frame(box, bg=C["card"])
        row.pack(fill="x", padx=16, pady=14)

        holder = tk.Frame(row, bg=C["info_bg"], width=58, height=58)
        holder.pack(side="left", padx=(0, 14))
        holder.pack_propagate(False)
        image = self.app.photo_pixmap(medicine["photo"], (58, 58))
        if image:
            tk.Label(holder, image=image, bg=C["info_bg"]).pack(fill="both", expand=True)
        else:
            tk.Label(
                holder, text="\U0001F48A", font=font(21), bg=C["info_bg"], fg=C["accent"]
            ).pack(expand=True)

        info = tk.Frame(row, bg=C["card"])
        info.pack(side="left", fill="x", expand=True)

        name_row = tk.Frame(info, bg=C["card"])
        name_row.pack(anchor="w")
        tk.Label(
            name_row, text=medicine["name"], font=font(14, "bold"),
            bg=C["card"], fg=C["ink"],
        ).pack(side="left")
        if not medicine["active"]:
            chip(name_row, "PAUSED", C["muted"], "#f1f5f9").pack(side="left", padx=(8, 0))

        meta = (
            f"{to12(medicine['time'])} every day  \u00b7  "
            f"{fmt_qty(medicine['quantity'])} {medicine['unit']}  \u00b7  "
            f"{FOOD_LABEL.get(medicine['food_rule'], 'No food rule')}"
        )
        tk.Label(
            info, text=meta, font=font(9), bg=C["card"], fg=C["muted"], anchor="w"
        ).pack(anchor="w", pady=(2, 0))
        if medicine["note"]:
            tk.Label(
                info, text=medicine["note"], font=font(9, "italic"),
                bg=C["card"], fg=C["muted"], anchor="w",
            ).pack(anchor="w")

        upcoming = self.app.db.next_for(medicine["id"])
        if medicine["active"] and upcoming is not None:
            next_text = f"Next: {due_label(upcoming['due'])}"
        elif medicine["active"]:
            next_text = "Next dose is generated automatically"
        else:
            next_text = "Reminders paused"
        tk.Label(
            info, text=next_text, font=font(8, "bold"), bg=C["card"], fg=C["accent"],
            anchor="w",
        ).pack(anchor="w", pady=(4, 0))

        actions = tk.Frame(row, bg=C["card"])
        actions.pack(side="right", padx=(12, 0))

        active_var = tk.IntVar(value=1 if medicine["active"] else 0)

        def toggle(mid=medicine["id"], var=active_var):
            wanted = bool(var.get())
            if not self.app.require_guardian("pause or resume reminders"):
                var.set(0 if wanted else 1)
                return
            self.app.db.set_active(mid, wanted)
            self.app.db.log(
                self.app.actor(),
                "Reminders resumed" if wanted else "Reminders paused",
                medicine["name"],
            )
            self.app.db.ensure_doses(dt.date.today(), dt.date.today() + dt.timedelta(days=2))
            self.app.refresh_all_pages()
            self.app.toast("Reminders on" if wanted else "Reminders paused")

        tk.Checkbutton(
            actions, text="Reminders on", variable=active_var, command=toggle,
            font=font(9), bg=C["card"], fg=C["ink"], activebackground=C["card"],
            activeforeground=C["ink"], selectcolor="white", cursor="hand2",
        ).pack(anchor="e", pady=(0, 6))

        button_row = tk.Frame(actions, bg=C["card"])
        button_row.pack(anchor="e")
        mk_button(
            button_row, "Edit",
            lambda med=medicine: self.app.open_edit_wizard(med),
            kind="secondary", size=9, padx=12, pady=5,
        ).pack(side="left", padx=(0, 6))
        mk_button(
            button_row, "Remove",
            lambda med=medicine: self._remove(med),
            kind="cardghost", size=9, padx=8, pady=5,
        ).pack(side="left")

    def _remove(self, medicine):
        if not self.app.require_guardian("remove a medicine"):
            return
        if not messagebox.askyesno(
            "Remove medicine",
            f"Stop reminding for '{medicine['name']}'?\n\nPast history will be kept.",
            parent=self,
        ):
            return
        self.app.db.archive_medicine(medicine["id"])
        self.app.db.log(self.app.actor(), "Medicine removed", medicine["name"])
        self.app.refresh_all_pages()
        self.app.toast("Medicine removed")


# ---------------------------------------------------------------------------
#  History page
# ---------------------------------------------------------------------------
class HistoryPage(tk.Frame):
    def __init__(self, parent, app):
        super().__init__(parent, bg=C["bg"])
        self.app = app
        self._row_map = {}
        self._current_rows = []
        self._medicine_map = {}

        inner = tk.Frame(self, bg=C["bg"])
        inner.pack(fill="both", expand=True, padx=26, pady=20)

        header = tk.Frame(inner, bg=C["bg"])
        header.pack(fill="x", pady=(0, 14))
        left = tk.Frame(header, bg=C["bg"])
        left.pack(side="left")
        tk.Label(
            left, text="Medicine history", font=font(21, "bold"), bg=C["bg"], fg=C["ink"]
        ).pack(anchor="w")
        tk.Label(
            left,
            text="Every dose that was taken, skipped or missed.",
            font=font(10), bg=C["bg"], fg=C["muted"],
        ).pack(anchor="w")

        self.range_var = tk.StringVar(value="Last 7 days")
        self.medicine_var = tk.StringVar(value="All medicines")
        self.status_var = tk.StringVar(value="Taken")
        self.search_var = tk.StringVar()

        filter_card = card(inner)
        filter_card.pack(fill="x", pady=(0, 10))
        filter_row = tk.Frame(filter_card, bg=C["card"])
        filter_row.pack(fill="x", padx=14, pady=12)

        def field(label, widget):
            box = tk.Frame(filter_row, bg=C["card"])
            box.pack(side="left", padx=(0, 12))
            tk.Label(
                box, text=label, font=font(8, "bold"), bg=C["card"], fg=C["muted"]
            ).pack(anchor="w")
            widget.pack(fill="x", pady=(2, 0))
            return widget

        range_box = field(
            "PERIOD",
            ttk.Combobox(
                filter_row, textvariable=self.range_var,
                values=["Today", "Last 7 days", "Last 30 days", "All time"],
                state="readonly", width=13,
            ),
        )
        self.medicine_box = field(
            "MEDICINE",
            ttk.Combobox(
                filter_row, textvariable=self.medicine_var, values=["All medicines"],
                state="readonly", width=22,
            ),
        )
        status_box = field(
            "STATUS",
            ttk.Combobox(
                filter_row, textvariable=self.status_var,
                values=["Taken", "All", "Skipped", "Missed"],
                state="readonly", width=11,
            ),
        )
        search_entry = field(
            "SEARCH NAME OR NOTE",
            tk.Entry(
                filter_row, textvariable=self.search_var, font=font(10), width=18,
                bg="white", fg=C["ink"], relief="flat", highlightthickness=1,
                highlightbackground=C["line"], highlightcolor=C["accent"],
            ),
        )
        apply_box = tk.Frame(filter_row, bg=C["card"])
        apply_box.pack(side="left", pady=(14, 0))
        mk_button(apply_box, "Apply", self.refresh, kind="primary", size=9).pack()

        for combobox in (range_box, self.medicine_box, status_box):
            combobox.bind("<<ComboboxSelected>>", lambda _e: self.refresh())
        search_entry.bind("<Return>", lambda _e: self.refresh())
        search_entry.configure(highlightthickness=2)

        summary_row = tk.Frame(inner, bg=C["bg"])
        summary_row.pack(fill="x", pady=(0, 8))
        self.summary_label = tk.Label(
            summary_row, text="", font=font(9, "bold"), bg=C["bg"], fg=C["muted"]
        )
        self.summary_label.pack(side="left")
        mk_button(
            summary_row, "Export CSV", self.export_csv, kind="secondary", size=9
        ).pack(side="right")

        tree_card = card(inner)
        tree_card.pack(fill="both", expand=True)
        tree_wrap = tk.Frame(tree_card, bg=C["card"])
        tree_wrap.pack(fill="both", expand=True, padx=10, pady=10)

        columns = ("date", "time", "medicine", "qty", "food", "status", "taken")
        self.tree = ttk.Treeview(tree_wrap, columns=columns, show="headings")
        headings = {
            "date": ("Date", 105, "w"),
            "time": ("Time", 90, "w"),
            "medicine": ("Medicine", 250, "w"),
            "qty": ("Quantity", 100, "w"),
            "food": ("Food", 120, "w"),
            "status": ("Status", 90, "w"),
            "taken": ("Taken at", 100, "w"),
        }
        for key, (title, width, anchor) in headings.items():
            self.tree.heading(key, text=title)
            self.tree.column(key, width=width, anchor=anchor, stretch=(key == "medicine"))

        scrollbar = ttk.Scrollbar(tree_wrap, orient="vertical", command=self.tree.yview)
        self.tree.configure(yscrollcommand=scrollbar.set)
        self.tree.pack(side="left", fill="both", expand=True)
        scrollbar.pack(side="right", fill="y")

        self.tree.tag_configure("taken", foreground=C["ok"])
        self.tree.tag_configure("skipped", foreground=C["muted"])
        self.tree.tag_configure("missed", foreground=C["bad"])
        self.tree.tag_configure("pending", foreground=C["ink"])
        self.tree.bind("<Double-1>", self._open_detail)

    def on_show(self):
        self.refresh()

    def _refresh_medicine_choices(self):
        medicines = self.app.db.medicines(include_archived=True)
        names = [medicine["name"] for medicine in medicines]
        self._medicine_map = {"All medicines": None}
        values = ["All medicines"]
        for medicine in medicines:
            label = medicine["name"]
            if names.count(medicine["name"]) > 1:
                label = f"{medicine['name']} (#{medicine['id']})"
            self._medicine_map[label] = medicine["id"]
            values.append(label)
        current = self.medicine_var.get()
        self.medicine_box.configure(values=values)
        if current not in self._medicine_map:
            self.medicine_var.set("All medicines")

    def refresh(self):
        self._refresh_medicine_choices()
        today = dt.date.today()
        period = self.range_var.get()
        if period == "Today":
            start_date, end_date = today, today + dt.timedelta(days=1)
        elif period == "Last 7 days":
            start_date, end_date = today - dt.timedelta(days=6), today + dt.timedelta(days=1)
        elif period == "Last 30 days":
            start_date, end_date = today - dt.timedelta(days=29), today + dt.timedelta(days=1)
        else:
            start_date, end_date = None, None

        status = self.status_var.get()
        statuses = {"Taken": ["taken"], "Skipped": ["skipped"], "Missed": ["missed"]}.get(status)
        start = f"{start_date} 00:00" if start_date else None
        end = f"{end_date} 00:00" if end_date else None
        medicine_id = self._medicine_map.get(self.medicine_var.get())
        search = self.search_var.get().strip() or None

        rows = self.app.db.history(
            start=start, end=end, statuses=statuses, medicine_id=medicine_id, search=search
        )
        self._current_rows = rows
        self._row_map.clear()
        clear_children(self.tree)
        for row in rows:
            when = parse_dt(row["due"])
            taken_at = parse_dt(row["taken_at"])
            iid = self.tree.insert(
                "",
                "end",
                values=(
                    when.strftime("%d %b %Y") if when else row["due"],
                    to12(when.strftime("%H:%M")) if when else "",
                    row["name"],
                    f"{fmt_qty(row['qty'] or 1)} {row['unit']}",
                    FOOD_SHORT.get(row["food_rule"], "No food rule"),
                    STATUS_TEXT.get(row["status"], row["status"].title()),
                    to12(taken_at.strftime("%H:%M")) if taken_at else "-",
                ),
                tags=(row["status"],),
            )
            self._row_map[iid] = row

        taken_count = sum(1 for row in rows if row["status"] == "taken")
        suffix = f"  \u00b7  {taken_count} taken" if rows else ""
        self.summary_label.configure(
            text=f"Showing {len(rows)} record" + ("s" if len(rows) != 1 else "") + suffix
        )

    def _open_detail(self, _event=None):
        selection = self.tree.selection()
        if not selection:
            return
        row = self._row_map.get(selection[0])
        if row is not None:
            DoseDetail(self, self.app, row)

    def export_csv(self):
        if not self._current_rows:
            self.app.toast("There is nothing to export", "warn")
            return
        path = filedialog.asksaveasfilename(
            parent=self,
            title="Export medicine history",
            defaultextension=".csv",
            initialfile=f"care_clock_history_{dt.date.today().strftime('%Y-%m-%d')}.csv",
            filetypes=[("CSV file", "*.csv")],
        )
        if not path:
            return
        try:
            with open(path, "w", newline="", encoding="utf-8-sig") as handle:
                writer = csv.writer(handle)
                writer.writerow(
                    ["Date", "Time", "Medicine", "Quantity", "Unit", "Food rule",
                     "Status", "Taken at", "Note"]
                )
                for row in self._current_rows:
                    when = parse_dt(row["due"])
                    taken_at = parse_dt(row["taken_at"])
                    writer.writerow(
                        [
                            when.strftime("%Y-%m-%d") if when else row["due"],
                            when.strftime("%H:%M") if when else "",
                            row["name"],
                            fmt_qty(row["qty"] or 1),
                            row["unit"],
                            FOOD_SHORT.get(row["food_rule"], ""),
                            STATUS_TEXT.get(row["status"], row["status"].title()),
                            taken_at.strftime("%Y-%m-%d %H:%M") if taken_at else "",
                            row["note"] or "",
                        ]
                    )
        except Exception as exc:
            messagebox.showerror("Export failed", str(exc), parent=self)
            return
        self.app.toast("History exported")


# ---------------------------------------------------------------------------
#  Family control page
# ---------------------------------------------------------------------------
class FamilyPage(tk.Frame):
    def __init__(self, parent, app):
        super().__init__(parent, bg=C["bg"])
        self.app = app

        inner = tk.Frame(self, bg=C["bg"])
        inner.pack(fill="both", expand=True, padx=26, pady=20)

        header = tk.Frame(inner, bg=C["bg"])
        header.pack(fill="x", pady=(0, 14))
        left = tk.Frame(header, bg=C["bg"])
        left.pack(side="left")
        tk.Label(
            left, text="Family control", font=font(21, "bold"), bg=C["bg"], fg=C["ink"]
        ).pack(anchor="w")
        tk.Label(
            left,
            text="Let a family member manage medicines when needed, safely.",
            font=font(10), bg=C["bg"], fg=C["muted"],
        ).pack(anchor="w")

        self.status_card = card(inner)
        self.status_card.pack(fill="x", pady=(0, 10))
        status_row = tk.Frame(self.status_card, bg=C["card"])
        status_row.pack(fill="x", padx=20, pady=18)

        self.icon_label = tk.Label(
            status_row, text="\U0001F513", font=font(32), bg=C["card"], fg=C["muted"]
        )
        self.icon_label.pack(side="left", padx=(0, 16))

        text_block = tk.Frame(status_row, bg=C["card"])
        text_block.pack(side="left", fill="x", expand=True)
        self.status_label = tk.Label(
            text_block, text="Family control is off", font=font(16, "bold"),
            bg=C["card"], fg=C["ink"],
        )
        self.status_label.pack(anchor="w")
        self.status_detail = tk.Label(
            text_block, text="", font=font(10), bg=C["card"], fg=C["muted"],
            wraplength=480, justify="left",
        )
        self.status_detail.pack(anchor="w", pady=(3, 0))
        self.today_label = tk.Label(
            text_block, text="", font=font(9, "bold"), bg=C["card"], fg=C["accent"]
        )
        self.today_label.pack(anchor="w", pady=(5, 0))

        buttons = tk.Frame(status_row, bg=C["card"])
        buttons.pack(side="right", padx=(16, 0))
        self.toggle_button = mk_button(
            buttons, "Turn on", self.toggle_family, kind="primary", size=10
        )
        self.toggle_button.pack(fill="x", pady=(0, 5))
        self.pin_button = mk_button(
            buttons, "Set / change PIN", self.change_pin, kind="secondary", size=9
        )
        self.pin_button.pack(fill="x", pady=(0, 5))
        self.unlock_button = mk_button(
            buttons, "Unlock", self.unlock, kind="secondary", size=9
        )
        self.unlock_button.pack(fill="x", pady=(0, 5))
        self.lock_button = mk_button(
            buttons, "Lock now", self.lock_now, kind="cardghost", size=9
        )
        self.lock_button.pack(fill="x")

        tip_card = card(inner)
        tip_card.pack(fill="x", pady=(0, 12))
        tip = tk.Frame(tip_card, bg=C["card"])
        tip.pack(fill="x", padx=20, pady=14)
        tk.Label(
            tip, text="How it works", font=font(10, "bold"), bg=C["card"], fg=C["ink"]
        ).pack(anchor="w")
        tk.Label(
            tip,
            text="With family control on, adding, editing or removing medicines and changing "
            "settings needs the family PIN. The person taking medicine can always press "
            "\u201cI took it\u201d, snooze or view the home page. Every action is written to "
            "the activity log below.\n\nKeep the PIN somewhere safe.",
            font=font(9), bg=C["card"], fg=C["muted"], wraplength=900, justify="left",
        ).pack(anchor="w", pady=(4, 0))

        log_header = tk.Frame(inner, bg=C["bg"])
        log_header.pack(fill="x", pady=(0, 6))
        tk.Label(
            log_header, text="Recent family activity", font=font(13, "bold"),
            bg=C["bg"], fg=C["ink"],
        ).pack(side="left")
        mk_button(
            log_header, "Refresh", self.refresh_activity, kind="secondary", size=8
        ).pack(side="right")

        log_card = card(inner)
        log_card.pack(fill="both", expand=True)
        log_wrap = tk.Frame(log_card, bg=C["card"])
        log_wrap.pack(fill="both", expand=True, padx=10, pady=10)

        self.activity_tree = ttk.Treeview(
            log_wrap, columns=("when", "who", "action", "detail"), show="headings"
        )
        for key, title, width in (
            ("when", "When", 150),
            ("who", "Who", 100),
            ("action", "Action", 190),
            ("detail", "Details", 380),
        ):
            self.activity_tree.heading(key, text=title)
            self.activity_tree.column(
                key, width=width, anchor="w", stretch=(key == "detail")
            )
        log_scroll = ttk.Scrollbar(
            log_wrap, orient="vertical", command=self.activity_tree.yview
        )
        self.activity_tree.configure(yscrollcommand=log_scroll.set)
        self.activity_tree.pack(side="left", fill="both", expand=True)
        log_scroll.pack(side="right", fill="y")

    def on_show(self):
        self.refresh()

    def refresh(self):
        enabled = self.app.family_enabled()
        unlocked = self.app.unlocked
        counts = self.app.db.counts_for(dt.date.today())
        taken = counts.get("taken", 0)
        total = sum(counts.values())
        self.today_label.configure(text=f"Today: {taken} of {total} doses taken")

        if enabled:
            if unlocked:
                self.icon_label.configure(text="\U0001F513", fg=C["warn"])
                self.status_label.configure(text="Family control is ON \u00b7 unlocked")
                self.status_detail.configure(
                    text="Changes are allowed for this session. Press \u201cLock now\u201d "
                    "when you have finished."
                )
            else:
                self.icon_label.configure(text="\U0001F512", fg=C["ok"])
                self.status_label.configure(text="Family control is ON \u00b7 locked")
                self.status_detail.configure(
                    text="Medicines and settings are protected. Press Unlock and enter the "
                    "PIN to make changes. Taking medicine stays available to everyone."
                )
        else:
            self.icon_label.configure(text="\U0001F513", fg=C["muted"])
            self.status_label.configure(text="Family control is off")
            self.status_detail.configure(
                text="Anyone using this device can add, edit or remove medicines and change "
                "settings. Turn family control on to protect those actions with a PIN."
            )

        self.toggle_button.configure(text="Turn off" if enabled else "Turn on")
        self.pin_button.configure(
            text="Change PIN" if self.app.pin_is_set() else "Set PIN"
        )
        self.unlock_button.configure(state="normal" if enabled and not unlocked else "disabled")
        self.lock_button.configure(state="normal" if enabled and unlocked else "disabled")
        self.refresh_activity()

    def refresh_activity(self):
        clear_children(self.activity_tree)
        for entry in self.app.db.activity(200):
            when = parse_dt(entry["ts"])
            self.activity_tree.insert(
                "",
                "end",
                values=(
                    when.strftime("%d %b %Y  %H:%M") if when else entry["ts"],
                    entry["actor"],
                    entry["action"],
                    entry["detail"],
                ),
            )

    def toggle_family(self):
        enabled = self.app.family_enabled()
        if enabled:
            if not self.app.require_guardian("turn off family control"):
                return
            if not messagebox.askyesno(
                "Turn off family control",
                "Anyone using this device will be able to change medicines and settings.\n\n"
                "Do you want to continue?",
                parent=self,
            ):
                return
            self.app.db.set_setting("family_enabled", "0")
            self.app.unlocked = True
            self.app.db.log(self.app.actor(), "Family control turned off", "")
            self.app.refresh_all_pages()
            self.app.toast("Family control is off")
        else:
            if not self.app.pin_is_set():
                if not self.app.set_pin_flow():
                    return
            self.app.db.set_setting("family_enabled", "1")
            self.app.unlocked = True
            self.app.db.log(self.app.actor(), "Family control turned on", "")
            self.app.refresh_all_pages()
            self.app.toast("Family control is on")

    def change_pin(self):
        self.app.set_pin_flow()
        self.refresh()

    def unlock(self):
        if self.app.unlocked:
            self.app.toast("Family controls are already unlocked")
            return
        if self.app.require_guardian("unlock family controls"):
            self.refresh()
            self.app.toast("Family controls unlocked")

    def lock_now(self):
        self.app.unlocked = False
        self.app.db.log("Family", "Family controls locked", "")
        self.app.update_family_status()
        self.refresh()
        self.app.toast("Family controls locked")


# <<<NEXT>>>
