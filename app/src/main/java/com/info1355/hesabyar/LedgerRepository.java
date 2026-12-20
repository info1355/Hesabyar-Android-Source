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
        if(!"TOMAN".equals(currency))throw new IllegalArgumentException("واحد پول فقط تومان است");
        SQLiteDatabase d=helper.getWritableDatabase();ContentValues v=new ContentValues();
        v.put("name",name.trim());v.put("type",type);v.put("currency","TOMAN");v.put("opening_balance",opening);v.put("created_at",System.currentTimeMillis());
        return d.insertOrThrow("accounts",null,v);
    }

    public long addBankAccount(String bankName,String accountLabel,String accountNumber,String cardNumber,String iban,long opening){
        if(bankName==null||bankName.trim().isEmpty())throw new IllegalArgumentException("نام بانک الزامی است");
        SQLiteDatabase d=helper.getWritableDatabase();d.beginTransaction();
        try{
            String label=(accountLabel==null||accountLabel.trim().isEmpty())?bankName.trim():accountLabel.trim();
            ContentValues a=new ContentValues();a.put("name",label);a.put("type","ASSET");a.put("currency","TOMAN");a.put("opening_balance",opening);a.put("created_at",System.currentTimeMillis());
            long id=d.insertOrThrow("accounts",null,a);
            ContentValues b=new ContentValues();b.put("account_id",id);b.put("bank_name",bankName.trim());b.put("account_number",accountNumber);b.put("card_number",cardNumber);b.put("iban",iban);
            d.insertOrThrow("bank_details",null,b);d.setTransactionSuccessful();return id;
        }finally{d.endTransaction();}
    }

    public long addContact(String name,String phone,String card,String address){
        if(name==null||name.trim().isEmpty())throw new IllegalArgumentException("نام شخص الزامی است");
        SQLiteDatabase d=helper.getWritableDatabase();d.beginTransaction();
        try{
            ContentValues v=new ContentValues();v.put("name",name.trim());v.put("phone",phone);v.put("card_number",card);v.put("address",address);v.put("created_at",System.currentTimeMillis());
            long contactId=d.insertOrThrow("contacts",null,v);
            long receivable=insertLinkedAccount(d,"طلب از "+name.trim(),"ASSET");
            long payable=insertLinkedAccount(d,"بدهی به "+name.trim(),"LIABILITY");
            linkContactAccount(d,contactId,receivable,"RECEIVABLE");
            linkContactAccount(d,contactId,payable,"PAYABLE");
            d.setTransactionSuccessful();return contactId;
        }finally{d.endTransaction();}
    }

    private long insertLinkedAccount(SQLiteDatabase d,String name,String type){
        ContentValues a=new ContentValues();a.put("name",name);a.put("type",type);a.put("currency","TOMAN");a.put("created_at",System.currentTimeMillis());
        return d.insertOrThrow("accounts",null,a);
    }
    private void linkContactAccount(SQLiteDatabase d,long contact,long account,String role){
        ContentValues v=new ContentValues();v.put("contact_id",contact);v.put("account_id",account);v.put("role",role);d.insertOrThrow("contact_accounts",null,v);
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
            if(!"TOMAN".equals(currency)||!"TOMAN".equals(creditCurrency))throw new IllegalArgumentException("تمام حساب‌ها باید بر مبنای تومان باشند");
            ContentValues e=new ContentValues();e.put("entry_date",System.currentTimeMillis());e.put("description",description.trim());e.put("kind",kind);e.put("created_at",System.currentTimeMillis());if(contactId!=null)e.put("contact_id",contactId);
            long id=d.insertOrThrow("journal_entries",null,e);line(d,id,debitAccount,amount,0);line(d,id,creditAccount,0,amount);d.setTransactionSuccessful();return id;
        }finally{d.endTransaction();}
    }

    public long contactAccountId(long contactId,String role){
        Cursor c=read().rawQuery("SELECT account_id FROM contact_accounts WHERE contact_id=? AND role=?",
                new String[]{String.valueOf(contactId),role});
        long id=c.moveToFirst()?c.getLong(0):-1;c.close();return id;
    }

    /** Records a newly issued loan: debit the person's receivable asset and credit the bank asset. */
    public long postLoanGiven(long amount,String description,long receivableAccountId,long bankAccountId,Long contactId){
        if(amount<=0)throw new IllegalArgumentException("مبلغ قرض باید بیشتر از صفر باشد");
        if(receivableAccountId==bankAccountId)throw new IllegalArgumentException("حساب طلب و بانک نمی‌توانند یکسان باشند");
        SQLiteDatabase d=helper.getWritableDatabase();d.beginTransaction();
        try{
            String receivableType=scalar(d,"SELECT type FROM accounts WHERE id=?",receivableAccountId);
            String bankType=scalar(d,"SELECT type FROM accounts WHERE id=?",bankAccountId);
            if(!"ASSET".equals(receivableType)||!"ASSET".equals(bankType))
                throw new IllegalArgumentException("برای پرداخت قرض، حساب طلب شخص و حساب بانکی معتبر لازم است");
            if(contactId!=null){
                Cursor link=d.rawQuery("SELECT COUNT(*) FROM contact_accounts WHERE contact_id=? AND account_id=? AND role='RECEIVABLE'",
                        new String[]{String.valueOf(contactId),String.valueOf(receivableAccountId)});
                boolean valid=link.moveToFirst()&&link.getInt(0)==1;link.close();
                if(!valid)throw new IllegalArgumentException("حساب طلب به پرونده این شخص متصل نیست");
            }
            ContentValues e=new ContentValues();
            e.put("entry_date",System.currentTimeMillis());
            e.put("description",description==null?"قرض پرداختی":description.trim());
            e.put("kind","TRANSFER");e.put("created_at",System.currentTimeMillis());
            if(contactId!=null)e.put("contact_id",contactId);
            long id=d.insertOrThrow("journal_entries",null,e);
            line(d,id,receivableAccountId,amount,0);
            line(d,id,bankAccountId,0,amount);
            d.setTransactionSuccessful();return id;
        }finally{d.endTransaction();}
    }

    /** Records a loan received: increase bank asset and the named person's payable liability. */
    public long postLoanReceived(long amount,String description,long bankAccountId,long payableAccountId,Long contactId){
        if(amount<=0)throw new IllegalArgumentException("مبلغ قرض باید بیشتر از صفر باشد");
        if(bankAccountId==payableAccountId)throw new IllegalArgumentException("حساب بانک و بدهی نمی‌توانند یکسان باشند");
        SQLiteDatabase d=helper.getWritableDatabase();d.beginTransaction();
        try{
            if(!"ASSET".equals(scalar(d,"SELECT type FROM accounts WHERE id=?",bankAccountId))
                    ||!"LIABILITY".equals(scalar(d,"SELECT type FROM accounts WHERE id=?",payableAccountId)))
                throw new IllegalArgumentException("حساب بانکی و بدهی معتبر لازم است");
            validateContactLink(d,contactId,payableAccountId,"PAYABLE");
            long id=insertTransferEntry(d,amount,description,contactId,bankAccountId,payableAccountId);
            d.setTransactionSuccessful();return id;
        }finally{d.endTransaction();}
    }

    /** Records repayment of a received loan; cannot repay more than the outstanding liability. */
    public long postLoanRepayment(long amount,String description,long payableAccountId,long bankAccountId,Long contactId){
        if(amount<=0)throw new IllegalArgumentException("مبلغ بازپرداخت باید بیشتر از صفر باشد");
        if(payableAccountId==bankAccountId)throw new IllegalArgumentException("حساب‌ها نمی‌توانند یکسان باشند");
        SQLiteDatabase d=helper.getWritableDatabase();d.beginTransaction();
        try{
            if(!"LIABILITY".equals(scalar(d,"SELECT type FROM accounts WHERE id=?",payableAccountId))
                    ||!"ASSET".equals(scalar(d,"SELECT type FROM accounts WHERE id=?",bankAccountId)))
                throw new IllegalArgumentException("حساب بدهی و بانک معتبر لازم است");
            if(balance(payableAccountId)<amount)throw new IllegalArgumentException("مبلغ از مانده بدهی بیشتر است");
            validateContactLink(d,contactId,payableAccountId,"PAYABLE");
            long id=insertTransferEntry(d,amount,description,contactId,payableAccountId,bankAccountId);
            d.setTransactionSuccessful();return id;
        }finally{d.endTransaction();}
    }

    /** Collects repayment of a loan previously issued to a person. */
    public long postReceivableCollection(long amount,String description,long bankAccountId,long receivableAccountId,Long contactId){
        if(amount<=0)throw new IllegalArgumentException("مبلغ دریافتی باید بیشتر از صفر باشد");
        if(bankAccountId==receivableAccountId)throw new IllegalArgumentException("حساب‌ها نمی‌توانند یکسان باشند");
        SQLiteDatabase d=helper.getWritableDatabase();d.beginTransaction();
        try{
            if(!"ASSET".equals(scalar(d,"SELECT type FROM accounts WHERE id=?",bankAccountId))
                    ||!"ASSET".equals(scalar(d,"SELECT type FROM accounts WHERE id=?",receivableAccountId)))
                throw new IllegalArgumentException("حساب بانک و طلب معتبر لازم است");
            if(balance(receivableAccountId)<amount)throw new IllegalArgumentException("مبلغ از مانده طلب بیشتر است");
            validateContactLink(d,contactId,receivableAccountId,"RECEIVABLE");
            long id=insertTransferEntry(d,amount,description,contactId,bankAccountId,receivableAccountId);
            d.setTransactionSuccessful();return id;
        }finally{d.endTransaction();}
    }

    private void validateContactLink(SQLiteDatabase d,Long contactId,long accountId,String role){
        if(contactId==null)return;
        Cursor c=d.rawQuery("SELECT COUNT(*) FROM contact_accounts WHERE contact_id=? AND account_id=? AND role=?",
                new String[]{String.valueOf(contactId),String.valueOf(accountId),role});
        boolean valid=c.moveToFirst()&&c.getInt(0)==1;c.close();
        if(!valid)throw new IllegalArgumentException("حساب به پرونده انتخاب‌شده متصل نیست");
    }

    private long insertTransferEntry(SQLiteDatabase d,long amount,String description,Long contactId,long debitAccount,long creditAccount){
        ContentValues e=new ContentValues();
        e.put("entry_date",System.currentTimeMillis());
        e.put("description",description==null?"انتقال بین حساب‌ها":description.trim());
        e.put("kind","TRANSFER");e.put("created_at",System.currentTimeMillis());
        if(contactId!=null)e.put("contact_id",contactId);
        long id=d.insertOrThrow("journal_entries",null,e);
        line(d,id,debitAccount,amount,0);line(d,id,creditAccount,0,amount);
        return id;
    }

    public long postPayableSettlement(long amount,String description,long payableAccountId,long bankAccountId,Long contactId){
        if(amount<=0)throw new IllegalArgumentException("مبلغ باید بیشتر از صفر باشد");
        if(payableAccountId==bankAccountId)throw new IllegalArgumentException("حساب‌ها نمی‌توانند یکسان باشند");
        SQLiteDatabase d=helper.getWritableDatabase();d.beginTransaction();
        try{
            String payableType=scalar(d,"SELECT type FROM accounts WHERE id=?",payableAccountId);
            String bankType=scalar(d,"SELECT type FROM accounts WHERE id=?",bankAccountId);
            if(!"LIABILITY".equals(payableType)||!"ASSET".equals(bankType))
                throw new IllegalArgumentException("برای تسویه بستانکار، حساب بدهی شخص و حساب بانکی معتبر لازم است");
            long outstanding=balance(payableAccountId);
            if(outstanding<amount)
                throw new IllegalArgumentException("مبلغ پرداختی از مانده بدهی ثبت‌شده به این شخص بیشتر است. مانده فعلی: "+outstanding+" تومان");
            ContentValues e=new ContentValues();
            e.put("entry_date",System.currentTimeMillis());
            e.put("description",description==null?"تسویه بدهی":description.trim());
            // TRANSFER is the existing allowed journal kind; lines correctly debit liability and credit asset.
            e.put("kind","TRANSFER");e.put("created_at",System.currentTimeMillis());
            if(contactId!=null)e.put("contact_id",contactId);
            long id=d.insertOrThrow("journal_entries",null,e);
            line(d,id,payableAccountId,amount,0);
            line(d,id,bankAccountId,0,amount);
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
            if(d.delete("journal_entries","id=?",new String[]{String.valueOf(entryId)})!=1)throw new IllegalStateException("حذف تراکنش انجام نشد");
            d.setTransactionSuccessful();
        }finally{d.endTransaction();}
    }

    private void line(SQLiteDatabase d,long entry,long account,long debit,long credit){
        ContentValues v=new ContentValues();v.put("entry_id",entry);v.put("account_id",account);v.put("debit",debit);v.put("credit",credit);d.insertOrThrow("journal_lines",null,v);
    }
    private String scalar(SQLiteDatabase d,String sql,long id){Cursor c=d.rawQuery(sql,new String[]{String.valueOf(id)});String s=c.moveToFirst()?c.getString(0):null;c.close();return s;}

    public long balance(long accountId){
        SQLiteDatabase d=helper.getReadableDatabase();Cursor c=d.rawQuery("SELECT a.opening_balance,a.type,COALESCE(SUM(l.debit),0),COALESCE(SUM(l.credit),0) FROM accounts a LEFT JOIN journal_lines l ON l.account_id=a.id WHERE a.id=? GROUP BY a.id",new String[]{String.valueOf(accountId)});
        if(!c.moveToFirst()){c.close();return 0;}long opening=c.getLong(0),debit=c.getLong(2),credit=c.getLong(3);String type=c.getString(1);c.close();
        return ("ASSET".equals(type)||"EXPENSE".equals(type))?opening+debit-credit:opening+credit-debit;
    }

    public long sumByType(String type){
        Cursor c=read().rawQuery("SELECT id FROM accounts WHERE active=1 AND type=?",new String[]{type});
        long total=0;while(c.moveToNext())total=Math.addExact(total,balance(c.getLong(0)));c.close();return total;
    }
    public long sumBankBalances(){
        Cursor c=read().rawQuery("SELECT account_id FROM bank_details",null);long total=0;
        while(c.moveToNext())total=Math.addExact(total,balance(c.getLong(0)));c.close();return total;
    }
    public long sumCounterparty(String role){
        Cursor c=read().rawQuery("SELECT ca.account_id FROM contact_accounts ca JOIN accounts a ON a.id=ca.account_id WHERE ca.role=? AND a.active=1",new String[]{role});
        long total=0;while(c.moveToNext())total=Math.addExact(total,balance(c.getLong(0)));c.close();return total;
    }
    public void close(){helper.close();}
}