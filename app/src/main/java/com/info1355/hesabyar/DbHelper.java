package com.info1355.hesabyar;

import android.content.*;
import android.database.sqlite.*;

public final class DbHelper extends SQLiteOpenHelper {
    public static final String DB_NAME="hesabyar.db";
    private static final int DB_VERSION=5;

    public DbHelper(Context context){super(context,DB_NAME,null,DB_VERSION);}

    @Override public void onConfigure(SQLiteDatabase db){
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE accounts(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,type TEXT NOT NULL CHECK(type IN ('ASSET','LIABILITY','EQUITY','INCOME','EXPENSE')),currency TEXT NOT NULL DEFAULT 'TOMAN' CHECK(currency='TOMAN'),opening_balance INTEGER NOT NULL DEFAULT 0 CHECK(opening_balance>=0),active INTEGER NOT NULL DEFAULT 1 CHECK(active IN (0,1)),created_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE contacts(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,phone TEXT,card_number TEXT,address TEXT,notes TEXT,created_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE bank_details(account_id INTEGER PRIMARY KEY,bank_name TEXT NOT NULL,account_number TEXT,card_number TEXT,iban TEXT,FOREIGN KEY(account_id) REFERENCES accounts(id) ON DELETE CASCADE)");
        db.execSQL("CREATE TABLE contact_accounts(contact_id INTEGER NOT NULL,account_id INTEGER NOT NULL UNIQUE,role TEXT NOT NULL CHECK(role IN ('RECEIVABLE','PAYABLE')),PRIMARY KEY(contact_id,role),FOREIGN KEY(contact_id) REFERENCES contacts(id) ON DELETE CASCADE,FOREIGN KEY(account_id) REFERENCES accounts(id) ON DELETE CASCADE)");
        db.execSQL("CREATE TABLE categories(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL UNIQUE,kind TEXT NOT NULL CHECK(kind IN ('INCOME','EXPENSE')))");
        db.execSQL("CREATE TABLE journal_entries(id INTEGER PRIMARY KEY AUTOINCREMENT,entry_date INTEGER NOT NULL,description TEXT NOT NULL,kind TEXT NOT NULL CHECK(kind IN ('INCOME','EXPENSE','TRANSFER','OPENING','ADJUSTMENT')),contact_id INTEGER,reference TEXT,created_at INTEGER NOT NULL,FOREIGN KEY(contact_id) REFERENCES contacts(id) ON DELETE SET NULL)");
        db.execSQL("CREATE TABLE journal_lines(id INTEGER PRIMARY KEY AUTOINCREMENT,entry_id INTEGER NOT NULL,account_id INTEGER NOT NULL,debit INTEGER NOT NULL DEFAULT 0 CHECK(debit>=0),credit INTEGER NOT NULL DEFAULT 0 CHECK(credit>=0),memo TEXT,FOREIGN KEY(entry_id) REFERENCES journal_entries(id) ON DELETE CASCADE,FOREIGN KEY(account_id) REFERENCES accounts(id),CHECK((debit>0 AND credit=0) OR (credit>0 AND debit=0)))");
        db.execSQL("CREATE INDEX idx_entries_date ON journal_entries(entry_date DESC)");
        db.execSQL("CREATE INDEX idx_lines_entry ON journal_lines(entry_id)");
        db.execSQL("CREATE INDEX idx_lines_account ON journal_lines(account_id)");
        db.execSQL("CREATE INDEX idx_bank_name ON bank_details(bank_name)");
        db.execSQL("CREATE INDEX idx_contact_accounts_role ON contact_accounts(role)");
        db.execSQL("CREATE TABLE budgets(id INTEGER PRIMARY KEY AUTOINCREMENT,category_id INTEGER NOT NULL,period TEXT NOT NULL,amount INTEGER NOT NULL CHECK(amount>0),FOREIGN KEY(category_id) REFERENCES categories(id))");
        db.execSQL("CREATE TABLE reminders(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT NOT NULL,due_at INTEGER NOT NULL,amount INTEGER NOT NULL DEFAULT 0 CHECK(amount>=0),contact_id INTEGER,done INTEGER NOT NULL DEFAULT 0 CHECK(done IN (0,1)),FOREIGN KEY(contact_id) REFERENCES contacts(id) ON DELETE SET NULL)");
        seed(db);
    }

    private void seed(SQLiteDatabase db){
        insertAccount(db,"کیف پول نقدی","ASSET");
        insertAccount(db,"درآمدهای عمومی","INCOME");
        insertAccount(db,"هزینه‌های عمومی","EXPENSE");
        insertAccount(db,"سرمایه اولیه","EQUITY");
        String[] expenses={"خوراک","حمل‌ونقل","قبوض","درمان","آموزش","خرید","سایر هزینه‌ها"};
        String[] incomes={"حقوق","فروش","هدیه","سایر درآمدها"};
        for(String name:expenses) insertCategory(db,name,"EXPENSE");
        for(String name:incomes) insertCategory(db,name,"INCOME");
    }

    private void insertAccount(SQLiteDatabase db,String name,String type){
        ContentValues values=new ContentValues();
        values.put("name",name);values.put("type",type);values.put("currency","TOMAN");
        values.put("created_at",System.currentTimeMillis());
        db.insertOrThrow("accounts",null,values);
    }

    private void insertCategory(SQLiteDatabase db,String name,String kind){
        ContentValues values=new ContentValues();values.put("name",name);values.put("kind",kind);
        db.insertOrThrow("categories",null,values);
    }

    // The owner explicitly approved a clean test-data reset for this rebuild.
    // Future schema changes must use non-destructive migrations from version 5 onward.
    @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion){
        // The owner approved a one-time clean reset for schemas older than v5.
        // Never repeat a destructive reset on later upgrades.
        if(oldVersion>=5)return;
        db.execSQL("DROP TABLE IF EXISTS reminders");
        db.execSQL("DROP TABLE IF EXISTS budgets");
        db.execSQL("DROP TABLE IF EXISTS journal_lines");
        db.execSQL("DROP TABLE IF EXISTS journal_entries");
        db.execSQL("DROP TABLE IF EXISTS contact_accounts");
        db.execSQL("DROP TABLE IF EXISTS bank_details");
        db.execSQL("DROP TABLE IF EXISTS categories");
        db.execSQL("DROP TABLE IF EXISTS contacts");
        db.execSQL("DROP TABLE IF EXISTS accounts");
        onCreate(db);
    }
}