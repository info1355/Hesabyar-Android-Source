package com.info1355.hesabyar;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.database.Cursor;
import java.io.*;
import java.net.*;
import java.text.NumberFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.SpeechService;
import org.vosk.android.RecognitionListener;
import org.json.JSONObject;

public class MainActivity extends Activity implements RecognitionListener {
    private static final int MIC_REQUEST=72;
    private static final String MODEL_URL="https://alphacephei.com/vosk/models/vosk-model-small-fa-0.42.zip";
    private static final String MODEL_DIR="vosk-model-small-fa-0.42";
    private LedgerRepository repo;
    private LinearLayout root,body;
    private final NumberFormat nf=NumberFormat.getInstance(new Locale("fa","IR"));
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Model speechModel;
    private SpeechService speechService;
    private TextView voiceStatus;
    private boolean voiceBusy=false;
    private boolean speechResultHandled=false;

    @Override public void onCreate(Bundle b){super.onCreate(b);repo=new LedgerRepository(this);showHome();}
    private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+0.5f);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);t.setTextDirection(View.TEXT_DIRECTION_RTL);t.setPadding(dp(12),dp(8),dp(12),dp(8));if(bold)t.setTypeface(null,Typeface.BOLD);return t;
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    private LinearLayout card(){LinearLayout l=column();l.setPadding(dp(10),dp(8),dp(10),dp(8));l.setBackground(shape(Color.WHITE,18));return l;}
    private Button button(String s,Runnable action){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(0xff145343);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffd8eee4));b.setOnClickListener(v->action.run());return b;}
    private EditText field(String hint,int type){EditText e=new EditText(this);e.setHint(hint);e.setInputType(type);e.setSingleLine(true);e.setGravity(Gravity.RIGHT);e.setTextDirection(View.TEXT_DIRECTION_RTL);return e;}
    private void shell(String title){
        ScrollView sc=new ScrollView(this);root=column();root.setPadding(dp(16),dp(14),dp(16),dp(26));root.setBackgroundColor(0xffeef5f1);root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);sc.addView(root);setContentView(sc);
        LinearLayout top=card();top.setBackground(shape(0xff123f35,20));top.addView(text("حساب‌یار",27,Color.WHITE,true));top.addView(text(title,14,0xffd5eee5,false));root.addView(top);
        LinearLayout nav=new LinearLayout(this);nav.setOrientation(0);nav.setGravity(Gravity.CENTER);nav.addView(button("خانه",this::showHome));nav.addView(button("ثبت",this::showEntry));nav.addView(button("حساب‌ها",this::showAccounts));nav.addView(button("اشخاص",this::showContacts));nav.addView(button("گزارش",this::showReports));root.addView(nav);
        body=column();body.setPadding(0,dp(8),0,0);root.addView(body);
    }
    private void addGap(){View v=new View(this);v.setLayoutParams(new LinearLayout.LayoutParams(1,dp(10)));body.addView(v);}
    private void showHome(){
        shell("مدیریت هوشمند دخل‌وخرج");
        long bank=repo.sumBankBalances();
        long receivable=repo.sumCounterparty("RECEIVABLE");
        long payable=repo.sumCounterparty("PAYABLE");
        long cashAndOther=repo.sumByType("ASSET")-bank-repo.sumCounterparty("RECEIVABLE");
        long assets=Math.addExact(Math.addExact(bank,cashAndOther),receivable);
        long net=assets-payable;
        LinearLayout summary=card();summary.setBackground(shape(0xff176b57,20));
        summary.addView(text("مجموع دارایی‌ها",14,0xffd9f4e9,false));
        summary.addView(text(nf.format(assets)+" تومان",28,Color.WHITE,true));
        summary.addView(text("خالص دارایی: "+nf.format(net)+" تومان",16,0xffd9f4e9,true));
        body.addView(summary);addGap();
        LinearLayout metrics=column();
        metrics.addView(metricCard("موجودی بانک‌ها",bank,0xff176b57));
        metrics.addView(metricCard("میزان بستانکاری / طلب",receivable,0xff087eaa));
        metrics.addView(metricCard("میزان بدهی",payable,0xffb45309));
        metrics.addView(metricCard("نقد و سایر دارایی‌ها",cashAndOther,0xff526b61));
        body.addView(metrics);addGap();
        LinearLayout voice=card();voice.setBackground(shape(0xffe4f3ec,18));
        voice.addView(text("دستیار صوتی فارسی",19,0xff145343,true));
        voice.addView(text("فرمان بده؛ متن و مبلغ را بررسی کن و سپس تأیید کن.",13,0xff49675e,false));
        Button mic=button("🎙 شروع فرمان صوتی",this::startVoice);mic.setTextSize(17);voice.addView(mic);
        voiceStatus=text("مدل فارسی هنوز دریافت نشده است (حدود ۵۳ مگابایت)",12,0xff49675e,false);voice.addView(voiceStatus);body.addView(voice);addGap();
        body.addView(text("حساب‌های بانکی",18,0xff173e34,true));
        Cursor banks=repo.read().rawQuery("SELECT a.id,b.bank_name,a.name FROM accounts a JOIN bank_details b ON b.account_id=a.id WHERE a.active=1 ORDER BY a.id",null);
        while(banks.moveToNext()){LinearLayout row=card();row.addView(text(banks.getString(1)+" • "+banks.getString(2),15,0xff203b34,true));row.addView(text(nf.format(repo.balance(banks.getLong(0)))+" تومان",18,0xff176b57,true));body.addView(row);addGap();}banks.close();
        body.addView(text("آخرین تراکنش‌ها",18,0xff173e34,true));
        Cursor h=repo.read().rawQuery("SELECT description,kind FROM journal_entries ORDER BY id DESC LIMIT 10",null);
        while(h.moveToNext()){LinearLayout row=card();row.addView(text(h.getString(0),15,0xff203b34,true));row.addView(text(h.getString(1),12,0xff71847d,false));body.addView(row);addGap();}h.close();
    }
    private LinearLayout metricCard(String label,long amount,int color){
        LinearLayout box=card();box.addView(text(label,13,color,true));box.addView(text(nf.format(amount)+" تومان",20,0xff173e34,true));return box;
    }
    private void showEntry(){
        shell("ثبت عملیات مالی");EditText amount=field("مبلغ به تومان",2),desc=field("شرح تراکنش",1);
        Spinner kind=new Spinner(this);String[] kinds={"هزینه","درآمد","انتقال بین حساب‌ها"};kind.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,kinds));
        Spinner cash=new Spinner(this),counter=new Spinner(this);body.addView(text("نوع عملیات",14,0xff314c43,true));body.addView(kind);body.addView(text("حساب بانکی یا نقدی",14,0xff314c43,true));body.addView(cash);body.addView(text("حساب مقابل",14,0xff314c43,true));body.addView(counter);
        Runnable update=()->{int k=kind.getSelectedItemPosition();fillAccounts(cash,"ASSET");fillAccounts(counter,k==0?"EXPENSE":(k==1?"INCOME":"ASSET"));};
        kind.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){update.run();}public void onNothingSelected(android.widget.AdapterView<?> p){}});update.run();
        body.addView(amount);body.addView(desc);body.addView(button("ثبت تراکنش",()->{try{long n=parseDigits(amount.getText().toString());long a=selectedId(cash,"ASSET");int k=kind.getSelectedItemPosition();String t=k==0?"EXPENSE":(k==1?"INCOME":"ASSET");long b=selectedId(counter,t);if(k==0)repo.post("EXPENSE",n,desc.getText().toString(),b,a,null);else if(k==1)repo.post("INCOME",n,desc.getText().toString(),a,b,null);else repo.post("TRANSFER",n,desc.getText().toString(),b,a,null);showHome();}catch(Exception e){alert(e.getMessage());}}));
    }
    private void fillAccounts(Spinner s,String type){ArrayList<String> names=new ArrayList<>();Cursor c=repo.read().rawQuery("SELECT name FROM accounts WHERE active=1 AND type=? ORDER BY id",new String[]{type});while(c.moveToNext())names.add(c.getString(0));c.close();s.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,names));}
    private long selectedId(Spinner s,String type){Cursor c=repo.read().rawQuery("SELECT id FROM accounts WHERE active=1 AND type=? ORDER BY id LIMIT 1 OFFSET "+s.getSelectedItemPosition(),new String[]{type});long id=c.moveToFirst()?c.getLong(0):-1;c.close();return id;}
    private long parseDigits(String s){
        if(s==null||s.trim().isEmpty())throw new IllegalArgumentException("مبلغ در فرمان پیدا نشد");
        String normalized=s.replace("ي","ی").replace("ك","ک").replace("‌"," ")
                .replace("٬","").replace(",","").replace("،"," ");
        StringBuilder converted=new StringBuilder();
        for(char ch:normalized.toCharArray()){
            if(ch>='۰'&&ch<='۹')converted.append((char)('0'+ch-'۰'));
            else if(ch>='٠'&&ch<='٩')converted.append((char)('0'+ch-'٠'));
            else converted.append(ch);
        }
        java.util.Map<String,Long> values=new java.util.HashMap<>();
        String[] units={"صفر","یک","دو","سه","چهار","پنج","شش","هفت","هشت","نه","ده","یازده","دوازده","سیزده","چهارده","پانزده","شانزده","هفده","هجده","نوزده"};
        for(int i=0;i<units.length;i++)values.put(units[i],(long)i);
        String[] tens={"بیست","سی","چهل","پنجاه","شصت","هفتاد","هشتاد","نود"};
        for(int i=0;i<tens.length;i++)values.put(tens[i],(long)(20+i*10));
        String[] hundreds={"صد","دویست","سیصد","چهارصد","پانصد","ششصد","هفتصد","هشتصد","نهصد"};
        for(int i=0;i<hundreds.length;i++)values.put(hundreds[i],(long)((i+1)*100));
        long total=0,group=0;
        String[] words=converted.toString().split("\\s+");
        try{
            for(String raw:words){
                String word=raw.replaceAll("^[^0-9\\u0600-\\u06FF]+|[^0-9\\u0600-\\u06FF]+$","");
                if(word.isEmpty()||"و".equals(word)||"تومان".equals(word)||"هزار تومان".equals(word))continue;
                if(word.matches("[0-9]+")){group=Math.addExact(group,Long.parseLong(word));continue;}
                Long value=values.get(word);
                if(value!=null){group=Math.addExact(group,value);continue;}
                long multiplier=0;
                if("هزار".equals(word))multiplier=1000L;
                else if("میلیون".equals(word))multiplier=1000000L;
                else if("میلیارد".equals(word))multiplier=1000000000L;
                if(multiplier>0){
                    total=Math.addExact(total,Math.multiplyExact(Math.max(group,1L),multiplier));
                    group=0;
                }
            }
            long result=Math.addExact(total,group);
            if(result<=0)throw new IllegalArgumentException("مبلغ در فرمان پیدا نشد");
            return result;
        }catch(NumberFormatException|ArithmeticException ex){
            throw new IllegalArgumentException("مبلغ واردشده معتبر یا در محدوده مجاز نیست.");
        }
    }
    private void showReports(){
        shell("گزارش‌های مالی");
        Calendar cal=Calendar.getInstance();cal.set(Calendar.DAY_OF_MONTH,1);cal.set(Calendar.HOUR_OF_DAY,0);cal.set(Calendar.MINUTE,0);cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);
        long from=cal.getTimeInMillis();
        Cursor c=repo.read().rawQuery("SELECT COALESCE(SUM(CASE WHEN e.kind='INCOME' THEN l.credit ELSE 0 END),0),COALESCE(SUM(CASE WHEN e.kind='EXPENSE' THEN l.debit ELSE 0 END),0),COUNT(DISTINCT e.id) FROM journal_entries e JOIN journal_lines l ON l.entry_id=e.id WHERE e.entry_date>=? AND e.kind IN ('INCOME','EXPENSE')",new String[]{String.valueOf(from)});
        long income=0,expense=0,count=0;if(c.moveToFirst()){income=c.getLong(0);expense=c.getLong(1);count=c.getLong(2);}c.close();
        LinearLayout summary=card();summary.setBackground(shape(0xff176b57,20));
        summary.addView(text("گزارش ماه جاری",18,Color.WHITE,true));
        summary.addView(text("درآمد: "+nf.format(income)+" تومان",17,Color.WHITE,true));
        summary.addView(text("هزینه: "+nf.format(expense)+" تومان",17,Color.WHITE,true));
        summary.addView(text("مانده خالص: "+nf.format(income-expense)+" تومان",19,0xffd9f4e9,true));
        summary.addView(text("تعداد عملیات درآمد و هزینه: "+nf.format(count),13,0xffd9f4e9,false));body.addView(summary);addGap();
        body.addView(text("گردش‌های اخیر",18,0xff173e34,true));
        Cursor recent=repo.read().rawQuery("SELECT id,entry_date,description,kind FROM journal_entries ORDER BY entry_date DESC,id DESC LIMIT 50",null);
        while(recent.moveToNext()){
            long entryId=recent.getLong(0);String description=recent.getString(2),kind=recent.getString(3);long date=recent.getLong(1);
            LinearLayout row=card();row.addView(text(description,15,0xff203b34,true));
            row.addView(text(kind+" • "+JalaliDate.format(new Date(date)),12,0xff61766d,false));
            if("INCOME".equals(kind)||"EXPENSE".equals(kind)||"TRANSFER".equals(kind)){
                row.addView(button("حذف تراکنش",()->new AlertDialog.Builder(this).setTitle("حذف تراکنش").setMessage("این تراکنش حذف شود؟ موجودی حساب‌ها پس از حذف دوباره محاسبه خواهد شد.").setNegativeButton("انصراف",null).setPositiveButton("حذف",(d,w)->{try{repo.deleteEntry(entryId);showReports();}catch(Exception ex){alert(ex.getMessage());}}).show()));
            }
            body.addView(row);addGap();
        }recent.close();
    }
    private void showAccounts(){
        shell("مدیریت حساب‌ها و بانک‌ها");
        body.addView(text("افزودن حساب بانکی",18,0xff145343,true));
        EditText bank=field("نام بانک",1),label=field("عنوان حساب",1),number=field("شماره حساب",3),cardNo=field("شماره کارت",3),iban=field("شماره شبا",1),opening=field("موجودی اولیه به تومان",2);
        body.addView(bank);body.addView(label);body.addView(number);body.addView(cardNo);body.addView(iban);body.addView(opening);
        body.addView(button("ثبت حساب بانکی",()->{try{
            long amount=opening.getText().toString().trim().isEmpty()?0:parseDigits(opening.getText().toString());
            repo.addBankAccount(bank.getText().toString(),label.getText().toString(),number.getText().toString(),cardNo.getText().toString(),iban.getText().toString(),amount);
            showAccounts();
        }catch(Exception e){alert(e.getMessage());}}));
        addGap();body.addView(text("افزودن حساب عمومی",18,0xff145343,true));
        EditText name=field("نام حساب",1);Spinner type=new Spinner(this);String[] labels={"دارایی نقدی","بدهی","درآمد","هزینه","سرمایه"};
        type.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,labels));body.addView(name);body.addView(type);
        body.addView(button("افزودن حساب",()->{try{String[] values={"ASSET","LIABILITY","INCOME","EXPENSE","EQUITY"};repo.addAccount(name.getText().toString(),values[type.getSelectedItemPosition()],"TOMAN",0);showAccounts();}catch(Exception e){alert(e.getMessage());}}));
    }
    private void showContacts(){
        shell("اشخاص، بدهکاران و بستانکاران");
        body.addView(text("ثبت شخص یا فروشگاه",18,0xff145343,true));
        EditText name=field("نام شخص یا فروشگاه",1),phone=field("تلفن",3),card=field("شماره کارت",3),address=field("نشانی",1);
        body.addView(name);body.addView(phone);body.addView(card);body.addView(address);
        body.addView(button("ذخیره شخص",()->{try{repo.addContact(name.getText().toString(),phone.getText().toString(),card.getText().toString(),address.getText().toString());showContacts();}catch(Exception e){alert(e.getMessage());}}));
        addGap();
        long receivable=repo.sumCounterparty("RECEIVABLE"),payable=repo.sumCounterparty("PAYABLE");
        body.addView(metricCard("مجموع بدهکاران به شما (طلب)",receivable,0xff087eaa));
        body.addView(metricCard("مجموع بستانکاران شما (بدهی)",payable,0xffb45309));
        body.addView(text("دفتر اشخاص و مانده حساب",18,0xff145343,true));
        Cursor people=repo.read().rawQuery("SELECT id,name FROM contacts ORDER BY name COLLATE NOCASE",null);
        while(people.moveToNext()){
            long id=people.getLong(0);String personName=people.getString(1);
            long receivableId=repo.contactAccountId(id,"RECEIVABLE"),payableId=repo.contactAccountId(id,"PAYABLE");
            long r=receivableId<0?0:repo.balance(receivableId),p=payableId<0?0:repo.balance(payableId);
            LinearLayout row=card();row.addView(text(personName,16,0xff203b34,true));
            row.addView(text("بدهکار به شما: "+nf.format(r)+" تومان",14,0xff087eaa,true));
            row.addView(text("بستانکار شما: "+nf.format(p)+" تومان",14,0xffb45309,true));
            row.addView(text("قرض پرداختیِ باقی‌مانده در طلب‌ها محاسبه می‌شود؛ تسویه آن باید جداگانه ثبت شود.",11,0xff65776f,false));
            body.addView(row);addGap();
        }
        people.close();
    }
    private void startVoice(){
        if(voiceBusy){stopVoice();return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC_REQUEST);return;}
        File dir=new File(getFilesDir(),"models/"+MODEL_DIR);
        if(new File(dir,"am/final.mdl").exists()){startRecognizer(dir);return;}
        new AlertDialog.Builder(this).setTitle("دریافت مدل فارسی").setMessage("برای فرمان صوتی کاملاً آفلاین، مدل فارسی Vosk باید یک‌بار دریافت شود. حجم دانلود حدود ۵۳ مگابایت است. پس از دریافت، تشخیص گفتار بدون اینترنت انجام می‌شود.").setNegativeButton("بعداً",null).setPositiveButton("دریافت مدل", (d,w)->downloadModel()).show();
    }
    private void downloadModel(){
        if(voiceStatus!=null)voiceStatus.setText("در حال دریافت مدل فارسی…");
        worker.execute(()->{
            File base=new File(getFilesDir(),"models");if(!base.exists())base.mkdirs();File zip=new File(base,"fa-model.zip");File temp=new File(base,MODEL_DIR+".tmp");
            try{
                URL url=new URL(MODEL_URL);HttpURLConnection con=(HttpURLConnection)url.openConnection();con.setConnectTimeout(20000);con.setReadTimeout(60000);con.connect();
                int total=con.getContentLength();try(InputStream in=new BufferedInputStream(con.getInputStream());FileOutputStream out=new FileOutputStream(zip)){byte[] buf=new byte[16384];int n;long got=0;while((n=in.read(buf))!=-1){out.write(buf,0,n);got+=n;if(total>0){final int p=(int)(got*100/total);handler.post(()->{if(voiceStatus!=null)voiceStatus.setText("دریافت مدل فارسی: "+p+"٪");});}}}
                if(temp.exists())deleteTree(temp);temp.mkdirs();
                try(ZipInputStream zin=new ZipInputStream(new BufferedInputStream(new FileInputStream(zip)))){ZipEntry e;while((e=zin.getNextEntry())!=null){File dest=new File(temp,e.getName());String rootPath=temp.getCanonicalPath()+File.separator;if(!dest.getCanonicalPath().startsWith(rootPath))throw new IOException("Invalid model archive");if(e.isDirectory())dest.mkdirs();else{File parent=dest.getParentFile();if(parent!=null)parent.mkdirs();try(FileOutputStream out=new FileOutputStream(dest)){byte[] b=new byte[16384];int n;while((n=zin.read(b))!=-1)out.write(b,0,n);}}zin.closeEntry();}}
                File modelDir=new File(temp,MODEL_DIR);if(!new File(modelDir,"am/final.mdl").exists())throw new IOException("مدل فارسی ناقص دریافت شده است");
                File finalDir=new File(base,MODEL_DIR);if(finalDir.exists())deleteTree(finalDir);if(!modelDir.renameTo(finalDir))throw new IOException("امکان آماده‌سازی مدل وجود ندارد");deleteTree(temp);zip.delete();
                handler.post(()->{if(voiceStatus!=null)voiceStatus.setText("مدل فارسی آماده است؛ از این پس آفلاین کار می‌کند.");startRecognizer(finalDir);});
            }catch(Exception e){handler.post(()->{if(voiceStatus!=null)voiceStatus.setText("دریافت ناموفق بود؛ اتصال اینترنت را بررسی کنید.");alert("دریافت مدل انجام نشد: "+e.getMessage());});}
        });
    }
    private void startRecognizer(File dir){
        try{if(speechModel==null)speechModel=new Model(dir.getAbsolutePath());Recognizer rec=new Recognizer(speechModel,16000.0f);speechService=new SpeechService(rec,16000.0f);speechResultHandled=false;speechService.startListening(this);voiceBusy=true;if(voiceStatus!=null)voiceStatus.setText("در حال شنیدن… فرمان را واضح بیان کنید.");}
        catch(Exception e){alert("راه‌اندازی تشخیص گفتار ناموفق بود: "+e.getMessage());}
    }
    private void stopVoice(){if(speechService!=null){speechService.stop();speechService.shutdown();speechService=null;}voiceBusy=false;if(voiceStatus!=null)voiceStatus.setText("شنود متوقف شد.");}
    @Override public void onResult(String s){handleSpeech(s);}
    @Override public void onFinalResult(String s){handleSpeech(s);}
    @Override public void onPartialResult(String s){ }
    @Override public void onError(Exception e){voiceBusy=false;handler.post(()->alert("خطای میکروفون یا تشخیص گفتار: "+e.getMessage()));}
    @Override public void onTimeout(){voiceBusy=false;handler.post(()->{if(voiceStatus!=null)voiceStatus.setText("زمان شنود پایان یافت.");});}
    private void handleSpeech(String raw){
        try{
            JSONObject o=new JSONObject(raw);
            String phrase=o.optString("text","").trim();
            if(phrase.isEmpty()||speechResultHandled)return;
            speechResultHandled=true;
            stopVoice();
            showVoiceDebugPanel(phrase);
        }catch(Exception ignored){}
    }

    private String normalizeVoiceText(String phrase){
        String s=phrase.replace("ي","ی").replace("ك","ک").replace("‌"," ").trim();
        StringBuilder out=new StringBuilder();
        for(char ch:s.toCharArray()){
            if(ch>='۰'&&ch<='۹')out.append((char)('0'+ch-'۰'));
            else if(ch>='٠'&&ch<='٩')out.append((char)('0'+ch-'٠'));
            else out.append(ch);
        }
        return s+"\n"+out.toString();
    }

    private String debugKind(String p){
        if(p.contains("انتقال"))return "انتقال";
        boolean expense=p.contains("هزینه")||p.contains("خرید")||p.contains("پرداخت");
        boolean income=p.contains("درآمد")||p.contains("حقوق")||p.contains("دریافت");
        if(expense&&income)return "نامشخص؛ هم‌زمان نشانه هزینه و درآمد وجود دارد";
        if(expense)return "هزینه";
        if(income)return "درآمد";
        return "نامشخص";
    }

    private EditText debugInput(String value,int lines){
        EditText e=new EditText(this);
        e.setText(value==null?"":value);
        e.setSingleLine(lines==1);
        e.setMinLines(lines);
        e.setGravity(Gravity.RIGHT|Gravity.TOP);
        e.setTextDirection(View.TEXT_DIRECTION_RTL);
        e.setTextSize(14);
        e.setPadding(dp(10),dp(8),dp(10),dp(8));
        e.setBackground(shape(0xfff1f5f2,12));
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|(lines>1?android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE:0));
        return e;
    }

    private EditText addDebugField(LinearLayout panel,String label,String value,int lines){
        panel.addView(text(label,13,0xff245447,true));
        EditText e=debugInput(value,lines);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin=dp(8);
        panel.addView(e,lp);
        return e;
    }

    private String firstAccountName(String type){
        Cursor c=repo.read().rawQuery("SELECT name FROM accounts WHERE active=1 AND type=? ORDER BY id LIMIT 1",new String[]{type});
        String name=c.moveToFirst()?c.getString(0):"حسابی پیدا نشد";
        c.close();
        return name;
    }

    private long accountIdByName(String name,String type){
        Cursor c=repo.read().rawQuery("SELECT id FROM accounts WHERE active=1 AND type=? AND name=? LIMIT 1",new String[]{type,name.trim()});
        long id=c.moveToFirst()?c.getLong(0):-1;
        c.close();
        return id;
    }

    private ArrayList<String> voiceBankNames(){
        ArrayList<String> out=new ArrayList<>();
        Cursor c=repo.read().rawQuery("SELECT a.name FROM accounts a JOIN bank_details b ON b.account_id=a.id WHERE a.active=1 ORDER BY a.id",null);
        while(c.moveToNext())out.add(c.getString(0));c.close();return out;
    }
    private ArrayList<String> voicePeopleNames(){
        ArrayList<String> out=new ArrayList<>();
        Cursor c=repo.read().rawQuery("SELECT name FROM contacts ORDER BY id",null);
        while(c.moveToNext())out.add(c.getString(0));c.close();return out;
    }
    private void showVoiceDebugPanel(String phrase){
        VoiceCommandParser.Result parsed=VoiceCommandParser.parse(phrase,voiceBankNames(),voicePeopleNames());
        LinearLayout panel=column();panel.setPadding(dp(12),dp(8),dp(12),dp(8));panel.setBackgroundColor(Color.WHITE);
        panel.addView(text("مدیر فرمان صوتی — بازبینی و ویرایش",19,0xff145343,true));
        panel.addView(text("متن فرمان قابل ویرایش است. حساب‌ها و اشخاص ثبت‌شده را از فهرست انتخاب کنید؛ اگر موردی وجود ندارد، از دکمه ثبت جدید استفاده کنید.",13,0xff65776f,false));
        EditText command=field("متن فرمان را اصلاح کنید",1);command.setSingleLine(false);command.setMinLines(2);command.setText(phrase);panel.addView(command);
        panel.addView(text("نوع عملیات را صریحاً انتخاب کنید",14,0xff145343,true));
        Spinner operationMode=new Spinner(this);
        operationMode.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,
                new String[]{"الف) انتقال از حساب مبدأ به حساب مقصد","ب) برداشت از حساب مبدأ و واریز به شخص"}));
        panel.addView(operationMode);
        Spinner personPurpose=new Spinner(this);
        personPurpose.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,
                new String[]{"قرض جدید — ایجاد طلب از شخص","تسویه بدهی قبلی — کاهش بدهی به شخص"}));
        panel.addView(text("ماهیت پرداخت به شخص (فقط در حالت ب)",13,0xff203b34,true));panel.addView(personPurpose);
        EditText amount=field("مبلغ به تومان",2);
        if(parsed.amountToman!=null)amount.setText(String.valueOf(parsed.amountToman));
        panel.addView(text("مبلغ (تومان)",13,0xff203b34,true));panel.addView(amount);
        ArrayList<String> banks=voiceBankNames();ArrayList<String> people=voicePeopleNames();
        Spinner source=new Spinner(this),destination=new Spinner(this),person=new Spinner(this);
        fillVoiceSpinner(source,banks,parsed.sourceHint);
        fillVoiceSpinner(destination,banks,parsed.destinationHint);
        fillVoiceSpinner(person,people,parsed.personHint);
        panel.addView(text("حساب مبدأ — پول از این حساب برداشت می‌شود",13,0xff203b34,true));panel.addView(source);
        panel.addView(text("حساب مقصد — فقط برای حالت الف؛ پول به این حساب واریز می‌شود",13,0xff203b34,true));panel.addView(destination);
        panel.addView(text("بستانکار / قرض‌گیرنده — فقط برای حالت ب",13,0xff203b34,true));panel.addView(person);
        LinearLayout addButtons=new LinearLayout(this);addButtons.setOrientation(LinearLayout.HORIZONTAL);
        Button addBank=button("＋ ثبت حساب جدید",()->showQuickVoiceBankForm(command.getText().toString(), ""));
        Button addPerson=button("＋ ثبت شخص جدید",()->showQuickVoicePersonForm(command.getText().toString(), ""));
        addButtons.addView(addBank,new LinearLayout.LayoutParams(0,-2,1));addButtons.addView(addPerson,new LinearLayout.LayoutParams(0,-2,1));panel.addView(addButtons);
        panel.addView(text("پس از انتخاب یا ثبت موارد، دکمه ثبت نهایی عملیات را بزنید. هیچ تراکنشی پیش از تأیید نهایی ثبت نمی‌شود.",12,0xff65776f,false));
        ScrollView sc=new ScrollView(this);sc.addView(panel);
        AlertDialog dialog=new AlertDialog.Builder(this).setView(sc).setNegativeButton("بستن",null).setNeutralButton("ضبط دوباره",null).setPositiveButton("ثبت نهایی عملیات",null).create();
        dialog.setOnShowListener(v->{
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(x->{dialog.dismiss();startVoice();});
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x->{
                String edited=command.getText().toString().trim();
                VoiceCommandParser.Result current=VoiceCommandParser.parse(edited,voiceBankNames(),voicePeopleNames());
                Long amountValue;
                try{amountValue=parseDigits(amount.getText().toString());}catch(Exception ex){alert("مبلغ را به تومان و به‌صورت معتبر وارد کنید.");return;}
                String src=spinnerValue(source),dst=spinnerValue(destination),who=spinnerValue(person);
                if(src.isEmpty()){alert("حساب مبدأ را انتخاب کنید یا با دکمه ثبت حساب جدید بسازید.");return;}
                if(operationMode.getSelectedItemPosition()==0){
                    if(dst.isEmpty()){alert("حساب مقصد را انتخاب کنید یا با دکمه ثبت حساب جدید بسازید.");return;}
                    if(src.equals(dst)){alert("حساب مبدأ و مقصد نمی‌توانند یکسان باشند.");return;}
                    dialog.dismiss();showTransferConfirmation(amountValue,src,dst);return;
                }
                if(who.isEmpty()){alert("بستانکار یا قرض‌گیرنده را انتخاب کنید یا شخص جدید ثبت کنید.");return;}
                dialog.dismiss();
                if(personPurpose.getSelectedItemPosition()==0)showLoanGivenConfirmation(amountValue,src,who);
                else showPayPersonConfirmation(amountValue,src,who);
                return;
            });
        });
        dialog.show();
    }
    private String voiceKindLabel(VoiceCommandParser.Kind kind){
        switch(kind){
            case PAY_PERSON:return "پرداخت به شخص / تسویه بدهی";
            case DEPOSIT:return "افزایش موجودی حساب";
            case TRANSFER:return "انتقال بین حساب‌ها";
            case INCOME:return "درآمد";
            case EXPENSE:return "هزینه";
            case RECEIVABLE:return "ثبت طلب";
            case PAYABLE:return "ثبت بدهی";
            case SETTLEMENT:return "تسویه";
            default:return "نامشخص — متن را ویرایش کنید";
        }
    }
    private void fillVoiceSpinner(Spinner spinner,ArrayList<String> values,String suggested){
        ArrayList<String> options=new ArrayList<>();options.add("— انتخاب کنید —");options.addAll(values);
        spinner.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,options));
        if(suggested!=null&&!suggested.trim().isEmpty()){
            for(int i=1;i<options.size();i++)if(VoiceCommandParser.normalize(options.get(i)).equals(VoiceCommandParser.normalize(suggested))){spinner.setSelection(i);break;}
        }
    }
    private String spinnerValue(Spinner spinner){
        Object selected=spinner.getSelectedItem();String value=selected==null?"":selected.toString();
        return value.startsWith("—")?"":value;
    }
    private void showTransferConfirmation(Long amount,String sourceName,String destinationName){
        if(amount==null||amount<=0){alert("مبلغ معتبر نیست.");return;}
        long sourceId=accountIdByName(sourceName,"ASSET"),destinationId=accountIdByName(destinationName,"ASSET");
        if(sourceId<0||destinationId<0||sourceId==destinationId){alert("حساب‌های مبدأ و مقصد معتبر و متفاوت انتخاب کنید.");return;}
        new AlertDialog.Builder(this).setTitle("تأیید انتقال")
            .setMessage("برداشت از: "+sourceName+"\nواریز به: "+destinationName+"\nمبلغ: "+nf.format(amount)+" تومان")
            .setNegativeButton("بازگشت",null).setPositiveButton("ثبت نهایی",(d,w)->{
                try{repo.post("TRANSFER",amount,"انتقال صوتی از "+sourceName+" به "+destinationName,destinationId,sourceId,null);showHome();}
                catch(Exception ex){alert("ثبت انتقال ناموفق بود: "+ex.getMessage());}
            }).show();
    }

    private long contactIdByName(String name){
        Cursor c=repo.read().rawQuery("SELECT id FROM contacts WHERE name=? COLLATE NOCASE ORDER BY id LIMIT 2",new String[]{name});
        long id=-1;if(c.moveToFirst()){id=c.getLong(0);if(c.moveToNext())id=-2;}c.close();return id;
    }
    private void showLoanGivenConfirmation(Long amount,String bankName,String personName){
        if(amount==null||amount<=0){alert("مبلغ معتبر تشخیص داده نشد.");return;}
        long bankId=accountIdByName(bankName,"ASSET");
        long contactId=contactIdByName(personName);
        if(bankId<0){alert("حساب بانکی مبدأ پیدا نشد؛ لطفاً حساب را بررسی کنید.");return;}
        if(contactId<0){alert(contactId==-2?"چند پرونده با این نام وجود دارد؛ شخص را دقیق‌تر انتخاب کنید.":"پرونده شخص پیدا نشد؛ ابتدا آن را ثبت کنید.");return;}
        long receivableId=repo.contactAccountId(contactId,"RECEIVABLE");
        if(receivableId<0){alert("حساب طلب این شخص پیدا نشد.");return;}
        new AlertDialog.Builder(this)
            .setTitle("تأیید پرداخت قرض")
            .setMessage("برداشت از حساب: "+bankName+"\\nقرض‌گیرنده: "+personName+"\\nمبلغ: "+nf.format(amount)+" تومان\\n\\nپس از تأیید، موجودی بانک کاهش و طلب شما از این شخص افزایش می‌یابد. بدهی قبلی او تغییر نمی‌کند.")
            .setNegativeButton("بازگشت",null)
            .setPositiveButton("تأیید و ثبت قرض",(d,w)->{
                try{
                    repo.postLoanGiven(amount,"قرض پرداختی به "+personName+" از "+bankName,receivableId,bankId,contactId);
                    showHome();
                }catch(Exception ex){alert("ثبت قرض انجام نشد: "+ex.getMessage());}
            }).show();
    }

    private void showPayPersonConfirmation(Long amount,String bankName,String personName){
        if(amount==null||amount<=0){alert("مبلغ معتبر تشخیص داده نشد.");return;}
        long bankId=accountIdByName(bankName,"ASSET");
        long contactId=contactIdByName(personName);
        if(bankId<0){alert("حساب بانکی مبدأ پیدا نشد؛ لطفاً حساب را دوباره بررسی کنید.");return;}
        if(contactId==-2){alert("چند پرونده با این نام وجود دارد؛ انتخاب شخص باید دقیق‌تر شود.");return;}
        if(contactId<0){alert("پرونده شخص پیدا نشد؛ ابتدا آن را ثبت کنید.");return;}
        long payableId=repo.contactAccountId(contactId,"PAYABLE");
        if(payableId<0){alert("حساب بستانکاری این شخص در سیستم پیدا نشد.");return;}
        long outstanding=repo.balance(payableId);
        if(outstanding<amount){
            alert("مانده بدهی ثبت‌شده به "+personName+" برابر "+nf.format(outstanding)+" تومان است. مبلغ فرمان "+nf.format(amount)+" تومان است. برای جلوگیری از ثبت اشتباه، پرداخت بیشتر از مانده بدهی مجاز نیست.");
            return;
        }
        new AlertDialog.Builder(this)
            .setTitle("تأیید پرداخت صوتی")
            .setMessage("برداشت از حساب: "+bankName+"\nپرداخت به بستانکار: "+personName+"\nمبلغ: "+nf.format(amount)+" تومان\nمانده بدهی پیش از پرداخت: "+nf.format(outstanding)+" تومان\n\nپس از تأیید، بدهی به این شخص کاهش می‌یابد.")
            .setNegativeButton("بازگشت",null)
            .setPositiveButton("تأیید و ثبت",(d,w)->{
                try{
                    repo.postPayableSettlement(amount,"پرداخت صوتی به "+personName+" از "+bankName,payableId,bankId,contactId);
                    showHome();
                }catch(Exception ex){alert("ثبت پرداخت انجام نشد: "+ex.getMessage());}
            }).show();
    }

    private void showDepositSourceDialog(Long amount,String destinationName){
        if(amount==null||amount<=0){alert("مبلغ معتبر برای ثبت وجود ندارد.");return;}
        new AlertDialog.Builder(this).setTitle("منبع وجه را مشخص کنید")
            .setMessage("مبلغ "+nf.format(amount)+" تومان به حساب «"+destinationName+"» اضافه شود. این مبلغ از کجا تأمین شده است؟")
            .setItems(new String[]{"درآمد جدید","انتقال از کیف پول نقدی","انتقال از یک حساب بانکی دیگر"},(d,which)->{
                try{
                    long destinationId=accountIdByName(destinationName,"ASSET");
                    if(destinationId<0)throw new IllegalArgumentException("حساب مقصد پیدا نشد.");
                    if(which==0){
                        long incomeId=firstAccount("INCOME");
                        if(incomeId<0)throw new IllegalArgumentException("حساب درآمد در سیستم وجود ندارد.");
                        new AlertDialog.Builder(this).setMessage("ثبت درآمد "+nf.format(amount)+" تومان در حساب "+destinationName+" تأیید می‌کنید؟")
                            .setNegativeButton("بازگشت",null).setPositiveButton("تأیید و ثبت",(x,y)->{
                                try{repo.post("INCOME",amount,"ثبت صوتی درآمد در "+destinationName,destinationId,incomeId,null);showHome();}
                                catch(Exception ex){alert("ثبت درآمد ناموفق بود: "+ex.getMessage());}
                            }).show();
                    }else if(which==1){
                        long cashId=accountIdByName("کیف پول نقدی","ASSET");
                        if(cashId<0||cashId==destinationId)throw new IllegalArgumentException("کیف پول نقدی معتبر پیدا نشد.");
                        new AlertDialog.Builder(this).setMessage("انتقال "+nf.format(amount)+" تومان از کیف پول نقدی به "+destinationName+" ثبت شود؟")
                            .setNegativeButton("بازگشت",null).setPositiveButton("تأیید و ثبت",(x,y)->{
                                try{repo.post("TRANSFER",amount,"انتقال صوتی از کیف پول نقدی به "+destinationName,destinationId,cashId,null);showHome();}
                                catch(Exception ex){alert("ثبت انتقال ناموفق بود: "+ex.getMessage());}
                            }).show();
                    }else{
                        ArrayList<String> names=voiceBankNames();
                        names.remove(destinationName);
                        if(names.isEmpty())throw new IllegalArgumentException("حساب بانکی دیگری برای انتقال ثبت نشده است.");
                        String[] labels=names.toArray(new String[0]);
                        new AlertDialog.Builder(this).setTitle("حساب مبدأ را انتخاب کنید").setItems(labels,(x,index)->{
                            long sourceId=accountIdByName(labels[index],"ASSET");
                            if(sourceId<0){alert("حساب مبدأ پیدا نشد.");return;}
                            new AlertDialog.Builder(this).setMessage("انتقال "+nf.format(amount)+" تومان از "+labels[index]+" به "+destinationName+" ثبت شود؟")
                                .setNegativeButton("بازگشت",null).setPositiveButton("تأیید و ثبت",(z,w)->{
                                    try{repo.post("TRANSFER",amount,"انتقال صوتی از "+labels[index]+" به "+destinationName,destinationId,sourceId,null);showHome();}
                                    catch(Exception ex){alert("ثبت انتقال ناموفق بود: "+ex.getMessage());}
                                }).show();
                        }).show();
                    }
                }catch(Exception ex){alert(ex.getMessage());}
            }).setNegativeButton("انصراف",null).show();
    }

    private void showQuickVoiceBankForm(String phrase,String suggested){
        LinearLayout box=column();box.setPadding(dp(12),dp(8),dp(12),dp(8));
        EditText bank=field("نام بانک",1),label=field("عنوان حساب (مثلاً مهر نورا)",1),number=field("شماره حساب (اختیاری)",1),cardNo=field("شماره کارت (اختیاری)",1),iban=field("شماره شبا (اختیاری)",1);
        String guess=suggested==null?"":suggested.trim();
        if(!guess.isEmpty()){label.setText(guess);bank.setText(guess);}
        box.addView(text("ثبت حساب بانکی جدید",18,0xff145343,true));box.addView(bank);box.addView(label);box.addView(number);box.addView(cardNo);box.addView(iban);
        new AlertDialog.Builder(this).setView(box).setNegativeButton("انصراف",null).setPositiveButton("ذخیره حساب", (d,w)->{
            try{String bankName=bank.getText().toString().trim();String accountLabel=label.getText().toString().trim();if(bankName.isEmpty()||accountLabel.isEmpty())throw new IllegalArgumentException("نام بانک و عنوان حساب الزامی است.");repo.addBankAccount(bankName,accountLabel,number.getText().toString(),cardNo.getText().toString(),iban.getText().toString(),0);showVoiceDebugPanel(phrase);}
            catch(Exception e){alert("ثبت حساب انجام نشد: "+e.getMessage());}
        }).show();
    }
    private void showQuickVoicePersonForm(String phrase,String suggested){
        LinearLayout box=column();box.setPadding(dp(12),dp(8),dp(12),dp(8));
        EditText name=field("نام و نام خانوادگی شخص",1),phone=field("شماره تماس (اختیاری)",1),card=field("شماره کارت (اختیاری)",1),address=field("نشانی (اختیاری)",1);
        if(suggested!=null&&!suggested.trim().isEmpty())name.setText(suggested.trim());
        box.addView(text("ثبت شخص یا فروشگاه جدید",18,0xff145343,true));box.addView(name);box.addView(phone);box.addView(card);box.addView(address);
        new AlertDialog.Builder(this).setView(box).setNegativeButton("انصراف",null).setPositiveButton("ذخیره شخص", (d,w)->{
            try{repo.addContact(name.getText().toString(),phone.getText().toString(),card.getText().toString(),address.getText().toString());showVoiceDebugPanel(phrase);}
            catch(Exception e){alert("ثبت شخص انجام نشد: "+e.getMessage());}
        }).show();
    }

    private long firstAccount(String type){Cursor c=repo.read().rawQuery("SELECT id FROM accounts WHERE active=1 AND type=? ORDER BY id LIMIT 1",new String[]{type});long id=c.moveToFirst()?c.getLong(0):-1;c.close();return id;}
    private void alert(String s){new AlertDialog.Builder(this).setMessage(s==null?"خطای نامشخص":s).setPositiveButton("باشه",null).show();}
    private void deleteTree(File f){if(f.isDirectory()){File[] a=f.listFiles();if(a!=null)for(File x:a)deleteTree(x);}f.delete();}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==MIC_REQUEST&&g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)startVoice();else if(r==MIC_REQUEST)alert("برای فرمان صوتی، اجازه میکروفون لازم است.");}
    @Override protected void onDestroy(){super.onDestroy();stopVoice();if(speechModel!=null)speechModel.close();worker.shutdownNow();if(repo!=null)repo.close();}
}
