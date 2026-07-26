package com.sadidnote.notes;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

public class DatabaseHelper extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "SecureNotesV2.db";
    private static final int DATABASE_VERSION = 1;

    public DatabaseHelper(Context context) {
        super(context, DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE notes(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, body TEXT)");
        db.execSQL("CREATE TABLE auth(pin TEXT PRIMARY KEY)");
        db.execSQL("CREATE TABLE sos(id INTEGER PRIMARY KEY DEFAULT 1, phone TEXT, email TEXT, is_enabled INTEGER DEFAULT 0)");
        
        ContentValues values = new ContentValues();
        values.put("id", 1);
        values.put("is_enabled", 0);
        db.insert("sos", null, values);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int old, int newV) {
        db.execSQL("DROP TABLE IF EXISTS notes");
        db.execSQL("DROP TABLE IF EXISTS auth");
        db.execSQL("DROP TABLE IF EXISTS sos");
        onCreate(db);
    }

    public void saveSOS(String phone, String email, boolean enabled) {
        SQLiteDatabase db = getWritableDatabase();
        ContentValues v = new ContentValues();
        v.put("id", 1);
        v.put("phone", phone);
        v.put("email", email);
        v.put("is_enabled", enabled ? 1 : 0);
        db.replace("sos", null, v);
    }

    public boolean isSOSEnabled() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.query("sos", new String[]{"is_enabled"}, "id=1", null, null, null, null);
        boolean enabled = false;
        if (c != null && c.moveToFirst()) {
            enabled = c.getInt(0) == 1;
            c.close();
        }
        return enabled;
    }

    public String[] getSOS() {
        SQLiteDatabase db = getReadableDatabase();
        Cursor c = db.query("sos", new String[]{"phone", "email"}, "id=1", null, null, null, null);
        if (c != null && c.moveToFirst()) {
            String[] data = {c.getString(0), c.getString(1)};
            c.close();
            return data;
        }
        return null;
    }

    public void insertNote(String t, String b) {
        ContentValues v = new ContentValues(); v.put("title", t); v.put("body", b);
        getWritableDatabase().insert("notes", null, v);
    }
    public void updateNote(int id, String t, String b) {
        ContentValues v = new ContentValues(); v.put("title", t); v.put("body", b);
        getWritableDatabase().update("notes", v, "id=?", new String[]{String.valueOf(id)});
    }
    public void deleteNote(int id) {
        getWritableDatabase().delete("notes", "id=?", new String[]{String.valueOf(id)});
    }
    public List<NotesActivity.Note> getAllNotes() {
        List<NotesActivity.Note> list = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery("SELECT * FROM notes ORDER BY id DESC", null);
        while (c.moveToNext()) { list.add(new NotesActivity.Note(c.getInt(0), c.getString(1), c.getString(2))); }
        c.close(); return list;
    }
    public boolean setPin(String p) {
        ContentValues v = new ContentValues(); v.put("pin", p);
        return getWritableDatabase().insert("auth", null, v) != -1;
    }
    public String getPin() {
        Cursor c = getReadableDatabase().query("auth", new String[]{"pin"}, null, null, null, null, null);
        if (c != null && c.moveToFirst()) { String p = c.getString(0); c.close(); return p; }
        return null;
    }
}
