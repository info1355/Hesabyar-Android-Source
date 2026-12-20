package com.info1355.hesabyar;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class VoiceCommandParserTest {
    @Test public void paymentToCreditorExtractsTomanAmountAndEntities() {
        VoiceCommandParser.Result r=VoiceCommandParser.parse(
            "مبلغ بیست هزار تومان از حساب مهر نورا برای عباس شوهانی واریز کن",
            Arrays.asList("مهر نورا"), Arrays.asList("عباس شوهانی"));
        assertEquals(VoiceCommandParser.Kind.PAY_PERSON,r.kind);
        assertEquals(Long.valueOf(20000),r.amountToman);
        assertEquals("مهر نورا",r.sourceAccount.value);
        assertEquals("عباس شوهانی",r.person.value);
        assertTrue(r.missing.toString(),r.missing.isEmpty());
    }

    @Test public void depositToSalaryAccountRequiresSourceClarification() {
        VoiceCommandParser.Result r=VoiceCommandParser.parse(
            "مبلغ پنج میلیون تومان به حساب مهر حقوقم اضافه کن",
            Arrays.asList("مهر حقوقم"), Collections.<String>emptyList());
        assertEquals(VoiceCommandParser.Kind.DEPOSIT,r.kind);
        assertEquals(Long.valueOf(5000000),r.amountToman);
        assertEquals("مهر حقوقم",r.destinationAccount.value);
        assertTrue(r.missing.contains("منبع وجه؛ درآمد جدید، وجه نقد یا حساب دیگر"));
    }

    @Test public void unknownAccountAndPersonAreNotSilentlyMatched() {
        VoiceCommandParser.Result r=VoiceCommandParser.parse(
            "مبلغ بیست هزار تومان از حساب مهر نورا برای عباس شوهانی واریز کن",
            Collections.<String>emptyList(), Collections.<String>emptyList());
        assertEquals(VoiceCommandParser.MatchState.NOT_FOUND,r.sourceAccount.state);
        assertEquals(VoiceCommandParser.MatchState.NOT_FOUND,r.person.state);
        assertFalse(r.readyForReview());
    }

    @Test public void numericTomanAmountIsParsed() {
        VoiceCommandParser.Result r=VoiceCommandParser.parse(
            "20000 تومان از حساب مهر نورا برای عباس شوهانی واریز کن",
            Arrays.asList("مهر نورا"), Arrays.asList("عباس شوهانی"));
        assertEquals(Long.valueOf(20000),r.amountToman);
    }
}