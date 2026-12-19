package com.info1355.hesabyar;

import android.content.*;
import android.database.*;
import android.database.sqlite.*;

public final class DbHelper extends SQLiteOpenHelper {
    public static final String DB_NAME="hesabyar_accounting.db";
    public DbHelper(Context c){super(c,DB_NAME,null,2);}
    @Override public void onConfigure(SQLiteDatabase db){super.onConfigure(db);db.setForeignKeyConstraintsEnabled(true);}
    @Override public void onCreate(SQLiteDatabase d){
        d.execSQL("CREATE TABLE accounts(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,type TEXT NOT NULL CHECK(type IN ('ASSET','LIABILITY','EQUITY','INCOME','EXPENSE')),currency TEXT NOT NULL DEFAULT 'IRR',opening_balance INTEGER NOT NULL DEFAULT 0,active INTEGER NOT NULL DEFAULT 1,created_at INTEGER NOT NULL)");
        d.execSQL("CREATE TABLE contacts(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,phone TEXT,card_number TEXT,address TEXT,notes TEXT,created_at INTEGER NOT NULL)");
        d.execSQL("CREATE TABLE categories(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL UNIQUE,kind TEXT NOT NULL CHECK(kind IN ('INCOME','EXPENSE')))");
        d.execSQL("CREATE TABLE journal_entries(id INTEGER PRIMARY KEY AUTOINCREMENT,entry_date INTEGER NOT NULL,description TEXT NOT NULL,kind TEXT NOT NULL,contact_id INTEGER,reference TEXT,created_at INTEGER NOT NULL,FOREIGN KEY(contact_id) REFERENCES contacts(id) ON DELETE SET NULL)");
        d.execSQL("CREATE TABLE journal_lines(id INTEGER PRIMARY KEY AUTOINCREMENT,entry_id INTEGER NOT NULL,account_id INTEGER NOT NULL,debit INTEGER NOT NULL DEFAULT 0 CHECK(debit>=0),credit INTEGER NOT NULL DEFAULT 0 CHECK(credit>=0),memo TEXT,FOREIGN KEY(entry_id) REFERENCES journal_entries(id) ON DELETE CASCADE,FOREIGN KEY(account_id) REFERENCES accounts(id),CHECK((debit>0 AND credit=0) OR (credit>0 AND debit=0)))");
        d.execSQL("CREATE INDEX idx_entries_date ON journal_entries(entry_date DESC)");
        d.execSQL("CREATE INDEX idx_lines_entry ON journal_lines(entry_id)");
        d.execSQL("CREATE INDEX idx_lines_account ON journal_lines(account_id)");
        d.execSQL("CREATE TABLE budgets(id INTEGER PRIMARY KEY AUTOINCREMENT,category_id INTEGER NOT NULL,period TEXT NOT NULL,amount INTEGER NOT NULL CHECK(amount>0),FOREIGN KEY(category_id) REFERENCES categories(id))");
        d.execSQL("CREATE TABLE reminders(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT NOT NULL,due_at INTEGER NOT NULL,amount INTEGER NOT NULL DEFAULT 0,contact_id INTEGER,done INTEGER NOT NULL DEFAULT 0,FOREIGN KEY(contact_id) REFERENCES contacts(id) ON DELETE SET NULL)");
        seed(d);
    }
    private void seed(SQLiteDatabase d){
        long now=System.currentTimeMillis();
        insertAccount(d,"کیف پول نقدی","ASSET");
        insertAccount(d,"درآمدهای عمومی","INCOME");
        insertAccount(d,"هزینه‌های عمومی","EXPENSE");
        insertAccount(d,"سرمایه اولیه","EQUITY");
        String[] ex={"خوراک","حمل‌ونقل","قبوض","درمان","آموزش","خرید","سایر هزینه‌ها"};
        String[] in={"حقوق","فروش","هدیه","سایر درآمدها"};
        for(String s:ex){ContentValues v=new ContentValues();v.put("name",s);v.put("kind","EXPENSE");d.insert("categories",null,v);}
        for(String s:in){ContentValues v=new ContentValues();v.put("name",s);v.put("kind","INCOME");d.insert("categories",null,v);}
    }
    private void insertAccount(SQLiteDatabase d,String n,String t){ContentValues v=new ContentValues();v.put("name",n);v.put("type",t);v.put("created_at",System.currentTimeMillis());d.insert("accounts",null,v);}
    @Override public void onUpgrade(SQLiteDatabase d,int oldV,int newV){
        if(oldV<2){
            d.execSQL("ALTER TABLE transactions RENAME TO old_transactions");
            onCreateFreshTables(d);
            d.execSQL("INSERT INTO journal_entries(entry_date,description,kind,created_at) SELECT created,COALESCE(note,''),CASE type WHEN 'income' THEN 'INCOME' ELSE 'EXPENSE' END,created FROM old_transactions");
            Cursor c=d.rawQuery("SELECT id,type,amount FROM old_transactions ORDER BY id",null);
            while(c.moveToNext()){
                long id=c.getLong(0),amount=c.getLong(2);String type=c.getString(1);
                long cash=accountId(d,"کیف پول نقدی"),counter=accountId(d,type.equals("income")?"درآمدهای عمومی":"هزینه‌های عمومی");
                ContentValues a=new ContentValues();a.put("entry_id",id);a.put("account_id",type.equals("income")?cash:counter);a.put("debit",type.equals("income")?amount:0);a.put("credit",type.equals("income")?0:amount);d.insert("journal_lines",null,a);
                ContentValues b=new ContentValues();b.put("entry_id",id);b.put("account_id",type.equals("income")?counter:cash);b.put("debit",type.equals("income")?0:amount);b.put("credit",type.equals("income")?amount:0);d.insert("journal_lines",null,b);
            }c.close();d.execSQL("DROP TABLE old_transactions");
        }
    }
    private void onCreateFreshTables(SQLiteDatabase d){
        d.execSQL("CREATE TABLE IF NOT EXISTS accounts(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,type TEXT NOT NULL,currency TEXT NOT NULL DEFAULT 'IRR',opening_balance INTEGER NOT NULL DEFAULT 0,active INTEGER NOT NULL DEFAULT 1,created_at INTEGER NOT NULL)");
        d.execSQL("CREATE TABLE IF NOT EXISTS contacts(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL,phone TEXT,card_number TEXT,address TEXT,notes TEXT,created_at INTEGER NOT NULL)");
        d.execSQL("CREATE TABLE IF NOT EXISTS categories(id INTEGER PRIMARY KEY AUTOINCREMENT,name TEXT NOT NULL UNIQUE,kind TEXT NOT NULL)");
        d.execSQL("CREATE TABLE IF NOT EXISTS journal_entries(id INTEGER PRIMARY KEY AUTOINCREMENT,entry_date INTEGER NOT NULL,description TEXT NOT NULL,kind TEXT NOT NULL,contact_id INTEGER,reference TEXT,created_at INTEGER NOT NULL)");
        d.execSQL("CREATE TABLE IF NOT EXISTS journal_lines(id INTEGER PRIMARY KEY AUTOINCREMENT,entry_id INTEGER NOT NULL,account_id INTEGER NOT NULL,debit INTEGER NOT NULL DEFAULT 0,credit INTEGER NOT NULL DEFAULT 0,memo TEXT,FOREIGN KEY(entry_id) REFERENCES journal_entries(id) ON DELETE CASCADE,FOREIGN KEY(account_id) REFERENCES accounts(id))");
        d.execSQL("CREATE INDEX IF NOT EXISTS idx_entries_date ON journal_entries(entry_date DESC)");
        d.execSQL("CREATE TABLE IF NOT EXISTS budgets(id INTEGER PRIMARY KEY AUTOINCREMENT,category_id INTEGER NOT NULL,period TEXT NOT NULL,amount INTEGER NOT NULL)");
        d.execSQL("CREATE TABLE IF NOT EXISTS reminders(id INTEGER PRIMARY KEY AUTOINCREMENT,title TEXT NOT NULL,due_at INTEGER NOT NULL,amount INTEGER NOT NULL DEFAULT 0,contact_id INTEGER,done INTEGER NOT NULL DEFAULT 0)");
        seed(d);
    }
    private long accountId(SQLiteDatabase d,String name){Cursor c=d.rawQuery("SELECT id FROM accounts WHERE name=?",new String[]{name});long id=c.moveToFirst()?c.getLong(0):1;c.close();return id;}
}
