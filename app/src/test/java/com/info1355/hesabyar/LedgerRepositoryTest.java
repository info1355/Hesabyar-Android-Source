package com.info1355.hesabyar;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class LedgerRepositoryTest {
    private Context context;
    private LedgerRepository repo;
    private long bankId;
    private long contactId;
    private long receivableId;
    private long payableId;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        context.deleteDatabase(DbHelper.DB_NAME);
        repo = new LedgerRepository(context);
        bankId = repo.addBankAccount("بانک مهر", "مهر نورا", "", "", "", 100000);
        contactId = repo.addContact("عباس شوهانی", "", "", "");
        receivableId = repo.contactAccountId(contactId, "RECEIVABLE");
        payableId = repo.contactAccountId(contactId, "PAYABLE");
    }

    @After public void tearDown() {
        if (repo != null) repo.close();
        context.deleteDatabase(DbHelper.DB_NAME);
    }

    @Test public void issuedLoanReducesBankAndCreatesExactlyOneReceivable() {
        long entry = repo.postLoanGiven(20000, "قرض به عباس", receivableId, bankId, contactId);

        assertTrue(entry > 0);
        assertEquals(80000, repo.balance(bankId));
        assertEquals(20000, repo.balance(receivableId));
        assertEquals(80000, repo.sumBankBalances());
        assertEquals(20000, repo.sumCounterparty("RECEIVABLE"));
        assertBalanced(entry);
    }

    @Test public void collectionReducesReceivableAndIncreasesBank() {
        repo.postLoanGiven(20000, "قرض", receivableId, bankId, contactId);
        long collection = repo.postReceivableCollection(5000, "بازپرداخت بخشی", bankId, receivableId, contactId);

        assertEquals(85000, repo.balance(bankId));
        assertEquals(15000, repo.balance(receivableId));
        assertBalanced(collection);
    }

    @Test public void receivedLoanAndRepaymentReduceLiabilityCorrectly() {
        repo.postLoanReceived(50000, "قرض دریافتی", bankId, payableId, contactId);
        assertEquals(150000, repo.balance(bankId));
        assertEquals(50000, repo.balance(payableId));

        long repayment = repo.postLoanRepayment(20000, "بازپرداخت قرض", payableId, bankId, contactId);
        assertEquals(130000, repo.balance(bankId));
        assertEquals(30000, repo.balance(payableId));
        assertBalanced(repayment);
    }

    @Test public void cannotCollectMoreThanReceivable() {
        repo.postLoanGiven(10000, "قرض", receivableId, bankId, contactId);
        try {
            repo.postReceivableCollection(10001, "دریافت نامعتبر", bankId, receivableId, contactId);
            fail("Over-collection must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(10000, repo.balance(receivableId));
            assertEquals(90000, repo.balance(bankId));
        }
    }

    @Test public void cannotRepayMoreThanPayable() {
        repo.postLoanReceived(10000, "قرض دریافتی", bankId, payableId, contactId);
        try {
            repo.postLoanRepayment(10001, "پرداخت نامعتبر", payableId, bankId, contactId);
            fail("Overpayment must be rejected");
        } catch (IllegalArgumentException expected) {
            assertEquals(10000, repo.balance(payableId));
            assertEquals(110000, repo.balance(bankId));
        }
    }

    private void assertBalanced(long entryId) {
        SQLiteDatabase db = repo.read();
        Cursor c = db.rawQuery(
            "SELECT COALESCE(SUM(debit),0), COALESCE(SUM(credit),0), COUNT(*) " +
            "FROM journal_lines WHERE entry_id=?",
            new String[]{String.valueOf(entryId)});
        assertTrue(c.moveToFirst());
        assertEquals(c.getLong(0), c.getLong(1));
        assertEquals(2, c.getInt(2));
        c.close();
    }
}
