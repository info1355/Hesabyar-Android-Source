package com.info1355.hesabyar;

import java.text.Normalizer;
import java.util.*;

/**
 * Conservative Persian voice-command parser.
 * It only extracts intent and entities; it never writes to the ledger.
 * Every financial mutation must be confirmed by the user.
 */
public final class VoiceCommandParser {
    public enum Kind { INCOME, EXPENSE, TRANSFER, PAY_PERSON, DEPOSIT, RECEIVABLE, PAYABLE, SETTLEMENT, UNKNOWN }
    public enum MatchState { MATCHED, NOT_FOUND, AMBIGUOUS, NOT_MENTIONED }

    public static final class Match {
        public final MatchState state;
        public final String value;
        public final List<String> candidates;
        Match(MatchState s,String v,List<String> c){state=s;value=v;candidates=Collections.unmodifiableList(c);}
    }

    public static final class Result {
        public final String raw;
        public final String normalized;
        public final Kind kind;
        public final Long amountToman;
        public final String amountText;
        public final Match bank;
        public final Match person;
        public final String sourceHint;
        public final String destinationHint;
        public final String personHint;
        public final Match sourceAccount;
        public final Match destinationAccount;
        public final List<String> missing;
        Result(String raw,String normalized,Kind kind,Long amount,String amountText,Match bank,Match person,String source,String destination,String personHint,Match sourceAccount,Match destinationAccount,List<String> missing){
            this.raw=raw;this.normalized=normalized;this.kind=kind;this.amountToman=amount;this.amountText=amountText;
            this.bank=bank;this.person=person;this.sourceHint=source;this.destinationHint=destination;this.personHint=personHint;this.sourceAccount=sourceAccount;this.destinationAccount=destinationAccount;
            this.missing=Collections.unmodifiableList(missing);
        }
        public boolean readyForReview(){return missing.isEmpty() && kind!=Kind.UNKNOWN && amountToman!=null && bank.state!=MatchState.AMBIGUOUS && person.state!=MatchState.AMBIGUOUS;}
    }

    private VoiceCommandParser(){}

    public static String normalize(String input){
        if(input==null)return "";
        String s=Normalizer.normalize(input,Normalizer.Form.NFKC)
                .replace('ي','ی').replace('ك','ک').replace('ۀ','ه')
                .replace('ؤ','و').replace('أ','ا').replace('إ','ا')
                .replace('\u200c',' ').replace('\u200f',' ').replace('\u200e',' ')
                .toLowerCase(Locale.ROOT).trim();
        StringBuilder b=new StringBuilder();
        for(char ch:s.toCharArray()){
            if(ch>='۰'&&ch<='۹')b.append((char)('0'+ch-'۰'));
            else if(ch>='٠'&&ch<='٩')b.append((char)('0'+ch-'٠'));
            else b.append(ch);
        }
        return b.toString().replaceAll("\\s+"," ").trim();
    }

    public static Result parse(String raw,List<String> bankNames,List<String> people){
        String s=normalize(raw);
        Kind kind=detectKind(s);
        Amount amount=extractAmount(s);
        String[] route=extractCommandEntities(s,kind);
        Match source=matchMention(route[0],bankNames);
        Match destination=matchMention(route[1],bankNames);
        Match bank=source.state==MatchState.MATCHED?source:destination;
        Match person=matchMention(route[2],people);
        ArrayList<String> missing=new ArrayList<>();
        if(kind==Kind.UNKNOWN)missing.add("نوع عملیات");
        if(amount.value==null)missing.add("مبلغ به تومان");
        if(kind==Kind.PAY_PERSON){
            if(source.state!=MatchState.MATCHED)missing.add(source.state==MatchState.AMBIGUOUS?"انتخاب حساب مبدأ":"انتخاب یا ایجاد حساب بانکی مبدأ");
            if(person.state!=MatchState.MATCHED)missing.add(person.state==MatchState.AMBIGUOUS?"انتخاب شخص":"انتخاب یا ایجاد پرونده شخص");
        } else if(kind==Kind.DEPOSIT){
            if(destination.state!=MatchState.MATCHED)missing.add(destination.state==MatchState.AMBIGUOUS?"انتخاب حساب مقصد":"انتخاب یا ایجاد حساب بانکی مقصد");
            missing.add("منبع وجه؛ درآمد جدید، وجه نقد یا حساب دیگر");
        } else if(kind==Kind.TRANSFER){
            if(source.state!=MatchState.MATCHED)missing.add("حساب مبدأ انتقال");
            if(destination.state!=MatchState.MATCHED)missing.add("حساب مقصد انتقال");
        } else if(kind==Kind.RECEIVABLE||kind==Kind.PAYABLE||kind==Kind.SETTLEMENT){
            if(person.state!=MatchState.MATCHED)missing.add("شخص یا فروشگاه طرف حساب");
        }
        if(source.state==MatchState.AMBIGUOUS)missing.add("انتخاب حساب مبدأ از موارد مشابه");
        if(destination.state==MatchState.AMBIGUOUS)missing.add("انتخاب حساب مقصد از موارد مشابه");
        if(person.state==MatchState.AMBIGUOUS)missing.add("انتخاب شخص از موارد مشابه");
        return new Result(raw,s,kind,amount.value,amount.text,bank,person,route[0],route[1],route[2],source,destination,missing);
    }

    private static Kind detectKind(String s){
        boolean payPerson=s.contains("از حساب") && hasAny(s,"برای") && hasAny(s,"واریز کن","پرداخت کن","بده");
        boolean deposit=!s.contains("از حساب") && hasAny(s,"به حساب") && hasAny(s,"اضافه کن","افزایش بده","واریز کن");
        boolean settlement=hasAny(s,"تسویه","صاف کن","پس داد","پس بده","تسویه کن");
        boolean transfer=hasAny(s,"انتقال بین حساب","از حساب به حساب","کارت به کارت","جابجا کن","جابه جا کن");
        boolean receivable=hasAny(s,"طلب دارم","باید بگیرم","بستانکارم","ازش طلب");
        boolean payable=hasAny(s,"بدهکارم","باید بدهم","باید پرداخت کنم","قرض گرفتم");
        boolean expense=hasAny(s,"خریدم","خرید کردم","پرداخت کردم","هزینه کردم","خرج کردم","برداشت کردم");
        boolean income=hasAny(s,"دریافت کردم","واریز شد","حقوق گرفتم","درآمد داشتم","به حسابم آمد","وصول کردم");
        int count=(payPerson?1:0)+(deposit?1:0)+(settlement?1:0)+(transfer?1:0)+(receivable?1:0)+(payable?1:0)+(expense?1:0)+(income?1:0);
        if(count!=1)return Kind.UNKNOWN;
        if(payPerson)return Kind.PAY_PERSON;
        if(deposit)return Kind.DEPOSIT;
        if(settlement)return Kind.SETTLEMENT;
        if(transfer)return Kind.TRANSFER;
        if(receivable)return Kind.RECEIVABLE;
        if(payable)return Kind.PAYABLE;
        if(expense)return Kind.EXPENSE;
        return Kind.INCOME;
    }

    // [0]=source account phrase, [1]=destination account phrase, [2]=person phrase.
    private static String[] extractCommandEntities(String s,Kind kind){
        String source="",destination="",person="";
        if(kind==Kind.PAY_PERSON){
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("از\\s+حساب\\s+(.+?)\\s+برای\\s+(.+?)\\s+(?:واریز کن|پرداخت کن|بده)").matcher(s);
            if(m.find()){source=m.group(1).trim();person=m.group(2).trim();}
        } else if(kind==Kind.DEPOSIT){
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("به\\s+حساب\\s+(.+?)\\s+(?:اضافه کن|افزایش بده|واریز کن)").matcher(s);
            if(m.find())destination=m.group(1).trim();
        } else if(kind==Kind.TRANSFER){
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("از\\s+حساب\\s+(.+?)\\s+به\\s+حساب\\s+(.+?)(?:\\s|$)").matcher(s);
            if(m.find()){source=m.group(1).trim();destination=m.group(2).trim();}
        }
        return new String[]{source,destination,person};
    }

    private static boolean hasAny(String s,String... terms){for(String t:terms)if(s.contains(normalize(t)))return true;return false;}

    private static final class Amount {final Long value;final String text;Amount(Long v,String t){value=v;text=t;}}
    private static Amount extractAmount(String s){
        // First prefer explicit numeric groups followed by currency or scale.
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?<![\\p{L}])([0-9][0-9,\\.]*)(?:\\s*(تومان|هزار|میلیون|میلیارد))?").matcher(s);
        Long found=null;String foundText="";
        while(m.find()){
            try{
                String digits=m.group(1).replace(",","").replace(".","");
                // Long numeric strings are commonly phone/card/account identifiers, not amounts.
                if(digits.length()>9)continue;
                long n=Long.parseLong(digits);
                String unit=m.group(2);
                if("هزار".equals(unit))n=Math.multiplyExact(n,1000L);
                else if("میلیون".equals(unit))n=Math.multiplyExact(n,1000000L);
                else if("میلیارد".equals(unit))n=Math.multiplyExact(n,1000000000L);
                if(found!=null)return new Amount(null,"بیش از یک عدد؛ مبلغ مبهم است");
                found=n;foundText=m.group();
            }catch(Exception e){return new Amount(null,"مبلغ خارج از محدوده مجاز");}
        }
        if(found!=null)return found>0?new Amount(found,foundText):new Amount(null,"مبلغ باید بیشتر از صفر باشد");

        String[] tokens=s.split(" ");
        long total=0,group=0;boolean seen=false;StringBuilder used=new StringBuilder();
        for(String w:tokens){
            Long v=smallNumbers().get(w);
            if(v!=null){group=Math.addExact(group,v);seen=true;used.append(w).append(' ');continue;}
            if("و".equals(w))continue;
            long scale=scale(w);
            if(scale>0){total=Math.addExact(total,Math.multiplyExact(Math.max(group,1),scale));group=0;seen=true;used.append(w).append(' ');}
        }
        if(!seen)return new Amount(null,"مبلغ تشخیص داده نشد");
        long value=Math.addExact(total,group);
        return value>0?new Amount(value,used.toString().trim()):new Amount(null,"مبلغ باید بیشتر از صفر باشد");
    }

    private static Map<String,Long> smallNumbers(){
        Map<String,Long> m=new HashMap<>();
        String[] ones={"صفر","یک","دو","سه","چهار","پنج","شش","هفت","هشت","نه","ده","یازده","دوازده","سیزده","چهارده","پانزده","شانزده","هفده","هجده","نوزده"};
        for(int i=0;i<ones.length;i++)m.put(ones[i],(long)i);
        String[] tens={"بیست","سی","چهل","پنجاه","شصت","هفتاد","هشتاد","نود"};
        for(int i=0;i<tens.length;i++)m.put(tens[i],20L+i*10);
        String[] hundreds={"صد","یکصد","دویست","سیصد","چهارصد","پانصد","ششصد","هفتصد","هشتصد","نهصد"};
        for(int i=0;i<hundreds.length;i++)m.put(hundreds[i],i==0?100L:(long)i*100);
        return m;
    }
    private static long scale(String w){if("هزار".equals(w))return 1000;if("میلیون".equals(w))return 1000000;if("میلیارد".equals(w))return 1000000000;return 0;}

    private static Match matchMention(String sentence,List<String> known){
        if(sentence==null||sentence.trim().isEmpty())return new Match(MatchState.NOT_MENTIONED,"",Collections.<String>emptyList());
        if(known==null||known.isEmpty())return new Match(MatchState.NOT_FOUND,"",Collections.<String>emptyList());
        ArrayList<String> hits=new ArrayList<>();
        for(String item:known){
            if(item==null||item.trim().isEmpty())continue;
            String n=normalize(item);
            if(sentence.contains(n))hits.add(item);
        }
        if(hits.isEmpty())return new Match(MatchState.NOT_FOUND,"",hits);
        if(hits.size()>1)return new Match(MatchState.AMBIGUOUS,"",hits);
        return new Match(MatchState.MATCHED,hits.get(0),hits);
    }

    private static String[] extractRoute(String s){
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?:از\\s+)(.{2,40}?)(?:\\s+به\\s+)(.{2,40}?)(?:\\s+(?:منتقل|واریز|بزن|انتقال)|$)").matcher(s);
        if(m.find())return new String[]{m.group(1).trim(),m.group(2).trim()};
        return new String[]{"",""};
    }
}