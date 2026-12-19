package com.info1355.hesabyar;

import android.app.Activity;
import android.os.Bundle;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.content.ContentValues;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.text.DecimalFormat;

public class MainActivity extends Activity {
    private DB db;
    private LinearLayout root, history;
    private TextView totals;
    private EditText amount, note;
    private Spinner kind;
    private final DecimalFormat fmt = new DecimalFormat("#,##0");

    public void onCreate(Bundle b) {
        super.onCreate(b);
        db = new DB();
        buildScreen();
        refresh();
    }

    private TextView text(String s, int size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(0xff202938);
        t.setGravity(Gravity.RIGHT); t.setTextDirection(View.TEXT_DIRECTION_RTL);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        t.setPadding(8, 10, 8, 10);
        return t;
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(18,18,18,18); root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(0xfff4f6fa);
        scroll.addView(root); setContentView(scroll);
        root.addView(text("حساب‌یار شخصی", 26, true));
        root.addView(text("مدیریت آفلاین دخل‌وخرج", 15, false));
        totals = text("", 19, true); totals.setBackgroundColor(0xffe2edf8); root.addView(totals);
        root.addView(text("ثبت تراکنش جدید", 20, true));
        kind = new Spinner(this);
        String[] kinds={"هزینه","درآمد"};
        kind.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, kinds));
        root.addView(kind);
        amount = new EditText(this); amount.setSingleLine(true); amount.setInputType(2);
        amount.setHint("مبلغ به تومان"); amount.setGravity(Gravity.RIGHT); root.addView(amount);
        note = new EditText(this); note.setSingleLine(true);
        note.setHint("شرح تراکنش (مثلاً خرید یا حقوق)"); note.setGravity(Gravity.RIGHT); root.addView(note);
        Button add = new Button(this); add.setText("ثبت تراکنش"); root.addView(add);
        add.setOnClickListener(v -> save());
        root.addView(text("آخرین تراکنش‌ها", 20, true));
        history = new LinearLayout(this); history.setOrientation(LinearLayout.VERTICAL); root.addView(history);
        Button refresh = new Button(this); refresh.setText("به‌روزرسانی"); refresh.setOnClickListener(v -> refresh()); root.addView(refresh);
        root.addView(text("اطلاعات فقط روی همین گوشی ذخیره می‌شود؛ برنامه برای ثبت اطلاعات به اینترنت نیاز ندارد.", 13, false));
    }

    private void save() {
        String raw=amount.getText().toString().trim();
        if(raw.isEmpty()){ amount.setError("مبلغ را وارد کنید"); return; }
        long value;
        try { value=Long.parseLong(raw.replace(",","")); } catch(Exception e){ amount.setError("مبلغ معتبر نیست"); return; }
        if(value<=0){ amount.setError("مبلغ باید بیشتر از صفر باشد"); return; }
        ContentValues cv=new ContentValues();
        cv.put("type", kind.getSelectedItemPosition()==0 ? "expense":"income");
        cv.put("amount",value); cv.put("note",note.getText().toString().trim());
        cv.put("created",System.currentTimeMillis());
        db.getWritableDatabase().insert("transactions",null,cv);
        amount.setText(""); note.setText(""); refresh();
        Toast.makeText(this,"تراکنش ذخیره شد",Toast.LENGTH_SHORT).show();
    }

    private void refresh() {
        SQLiteDatabase d=db.getReadableDatabase();
        Cursor c=d.rawQuery("SELECT COALESCE(SUM(CASE WHEN type='income' THEN amount ELSE 0 END),0), COALESCE(SUM(CASE WHEN type='expense' THEN amount ELSE 0 END),0) FROM transactions",null);
        long income=0,expense=0; if(c.moveToFirst()){income=c.getLong(0);expense=c.getLong(1);} c.close();
        totals.setText("مجموع درآمد: "+fmt.format(income)+" تومان\nمجموع هزینه: "+fmt.format(expense)+" تومان\nمانده: "+fmt.format(income-expense)+" تومان");
        history.removeAllViews();
        Cursor h=d.rawQuery("SELECT type,amount,note,created FROM transactions ORDER BY id DESC LIMIT 50",null);
        while(h.moveToNext()){
            String label=(h.getString(0).equals("income")?"درآمد  +":"هزینه  −")+"  "+fmt.format(h.getLong(1))+" تومان";
            String memo=h.getString(2); if(memo==null||memo.isEmpty()) memo="بدون شرح";
            history.addView(text(label+"\n"+memo,16,true));
            View line=new View(this); line.setBackgroundColor(0xffdce2e9);
            history.addView(line,new LinearLayout.LayoutParams(-1,1));
        }
        h.close();
    }

    class DB extends SQLiteOpenHelper {
        DB(){super(MainActivity.this,"hesabyar.db",null,1);}
        public void onCreate(SQLiteDatabase d){d.execSQL("CREATE TABLE transactions(id INTEGER PRIMARY KEY AUTOINCREMENT,type TEXT NOT NULL,amount INTEGER NOT NULL,note TEXT,created INTEGER NOT NULL)");}
        public void onUpgrade(SQLiteDatabase d,int oldV,int newV){}
    }
}
