package com.info1355.hesabyar;

import android.content.*;
import android.database.*;
import android.database.sqlite.*;
import java.util.*;

public final class LedgerRepository {
    private final DbHelper helper;
    public LedgerRepository(Context c){helper=new DbHelper(c);}
    public SQLiteDatabase read(){return helper.getReadableDatabase();}
    public long addAccount(String name,String type,String currency,long opening){
        if(name==null||name.trim().isEmpty())throw new IllegalArgumentException("نام حساب الزامی است");
        if(opening<0)throw new IllegalArgumentException("موجودی اولیه نمی‌تواند منفی باشد");
        SQLiteDatabase d=helper.getWritableDatabase();ContentValues v=new ContentValues();v.put("name",name.trim());v.put("type",type);v.put("currency",currency);v.put("opening_balance",opening);v.put("created_at",System.currentTimeMillis());return d.insertOrThrow("accounts",null,v);
    }
    public long addContact(String name,String phone,String card,String address){
        if(name==null||name.trim().isEmpty())throw new IllegalArgumentException("نام شخص الزامی است");
        ContentValues v=new ContentValues();v.put("name",name.trim());v.put("phone",phone);v.put("card_number",card);v.put("address",address);v.put("created_at",System.currentTimeMillis());return helper.getWritableDatabase().insertOrThrow("contacts",null,v);
    }
    public long post(String kind,long amount,String description,long debitAccount,long creditAccount,Long contactId){
        if(!"INCOME".equals(kind)&&!"EXPENSE".equals(kind)&&!"TRANSFER".equals(kind))throw new IllegalArgumentException("نوع عملیات مالی معتبر نیست");
        if(amount<=0)throw new IllegalArgumentException("مبلغ باید بیشتر از صفر باشد");
        if(debitAccount==creditAccount)throw new IllegalArgumentException("حساب بدهکار و بستانکار نباید یکسان باشند");
        if(description==null||description.trim().isEmpty())description="بدون شرح";
        SQLiteDatabase d=helper.getWritableDatabase();d.beginTransaction();
        try{
            String debitType=scalar(d,"SELECT type FROM accounts WHERE id=?",debitAccount);
            String creditType=scalar(d,"SELECT type FROM accounts WHERE id=?",creditAccount);
            if(debitType==null||creditType==null)throw new IllegalArgumentException("حساب انتخاب‌شده معتبر نیست");
            if("INCOME".equals(kind)&&!("ASSET".equals(debitType)&&"INCOME".equals(creditType)))throw new IllegalArgumentException("برای درآمد، حساب دارایی باید بدهکار و حساب درآمد بستانکار باشد");
            if("EXPENSE".equals(kind)&&!("EXPENSE".equals(debitType)&&"ASSET".equals(creditType)))throw new IllegalArgumentException("برای هزینه، حساب هزینه باید بدهکار و حساب دارایی بستانکار باشد");
            if("TRANSFER".equals(kind)&&!("ASSET".equals(debitType)&&"ASSET".equals(creditType)))throw new IllegalArgumentException("برای انتقال، هر دو حساب باید از نوع دارایی باشند");
            String currency=scalar(d,"SELECT currency FROM accounts WHERE id=?",debitAccount);
            String creditCurrency=scalar(d,"SELECT currency FROM accounts WHERE id=?",creditAccount);
            if(currency==null||creditCurrency==null)throw new IllegalArgumentException("حساب انتخاب‌شده معتبر نیست");
            if(!"TOMAN".equals(currency)||!"TOMAN".equals(creditCurrency))throw new IllegalArgumentException("تمام حساب‌ها باید بر مبنای تومان باشند");
            ContentValues e=new ContentValues();e.put("entry_date",System.currentTimeMillis());e.put("description",description.trim());e.put("kind",kind);e.put("created_at",System.currentTimeMillis());if(contactId!=null)e.put("contact_id",contactId);
            long id=d.insertOrThrow("journal_entries",null,e);
            line(d,id,debitAccount,amount,0);line(d,id,creditAccount,0,amount);
            d.setTransactionSuccessful();return id;
        }finally{d.endTransaction();}
    }
    public void deleteEntry(long entryId){
        SQLiteDatabase d=helper.getWritableDatabase();d.beginTransaction();
        try{
            Cursor c=d.rawQuery("SELECT kind FROM journal_entries WHERE id=?",new String[]{String.valueOf(entryId)});
            if(!c.moveToFirst()){c.close();throw new IllegalArgumentException("تراکنش پیدا نشد");}
            String kind=c.getString(0);c.close();
            if(!"INCOME".equals(kind)&&!"EXPENSE".equals(kind)&&!"TRANSFER".equals(kind))throw new IllegalArgumentException("این سند قابل حذف از این بخش نیست");
            int rows=d.delete("journal_entries","id=?",new String[]{String.valueOf(entryId)});
            if(rows!=1)throw new IllegalStateException("حذف تراکنش انجام نشد");
            d.setTransactionSuccessful();
        }finally{d.endTransaction();}
    }
    private void line(SQLiteDatabase d,long entry,long account,long debit,long credit){ContentValues v=new ContentValues();v.put("entry_id",entry);v.put("account_id",account);v.put("debit",debit);v.put("credit",credit);d.insertOrThrow("journal_lines",null,v);}
    private String scalar(SQLiteDatabase d,String sql,long id){Cursor c=d.rawQuery(sql,new String[]{String.valueOf(id)});String s=c.moveToFirst()?c.getString(0):null;c.close();return s;}
    public long balance(long accountId){
        SQLiteDatabase d=helper.getReadableDatabase();Cursor c=d.rawQuery("SELECT a.opening_balance,a.type,COALESCE(SUM(l.debit),0),COALESCE(SUM(l.credit),0) FROM accounts a LEFT JOIN journal_lines l ON l.account_id=a.id WHERE a.id=? GROUP BY a.id",new String[]{String.valueOf(accountId)});
        if(!c.moveToFirst()){c.close();return 0;}long opening=c.getLong(0),debit=c.getLong(2),credit=c.getLong(3);String type=c.getString(1);c.close();
        return ("ASSET".equals(type)||"EXPENSE".equals(type))?opening+debit-credit:opening+credit-debit;
    }
    public void close(){helper.close();}
}
