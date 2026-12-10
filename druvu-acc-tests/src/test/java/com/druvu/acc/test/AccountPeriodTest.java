package com.druvu.acc.test;

import static com.druvu.acc.api.entity.CommodityId.CHF;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.druvu.acc.api.AccStore;
import com.druvu.acc.api.WritableAccStore;
import com.druvu.acc.api.entity.Account;
import com.druvu.acc.api.entity.AccountType;
import com.druvu.acc.api.entity.Amount;
import com.druvu.acc.api.entity.Split;
import com.druvu.acc.api.entity.Transaction;
import com.druvu.acc.api.service.AccountService;
import java.math.BigDecimal;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.List;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

/**
 * Covers the sums between two dates on {@link AccountService} and the splits of a period on {@link AccStore}.
 *
 * <p>The {@code common.gnucash} fixture posts one transaction a day from {@code Revenus} into {@code Actif}: 100 on 12
 * Jan 2026, 200 on the 13th, 300 on the 14th, 400 on the 15th and 500 on the 17th.
 */
public class AccountPeriodTest {

    private static final LocalDate JAN_13 = LocalDate.of(2026, 1, 13);
    private static final LocalDate JAN_14 = LocalDate.of(2026, 1, 14);
    private static final LocalDate JAN_15 = LocalDate.of(2026, 1, 15);
    private static final LocalDate JAN_17 = LocalDate.of(2026, 1, 17);
    private static final LocalDate FEB_1 = LocalDate.of(2026, 2, 1);
    private static final LocalDate FEB_28 = LocalDate.of(2026, 2, 28);

    private Path book;
    private AccStore store;
    private AccountService accounts;
    private String actifId;
    private String revenusId;

    @BeforeClass
    public void loadBook() throws URISyntaxException {
        book = Paths.get(AccountPeriodTest.class.getResource("/common.gnucash").toURI());
        store = AccStore.load(book);
        accounts = AccountService.create(store, "Root Account");
        actifId = accounts.accountByName("Actif").id();
        revenusId = accounts.accountByName("Revenus").id();
    }

    @Test
    public void balanceOfAPeriodCountsOnlyWhatWasPostedInside() {
        // 200 + 300 + 400: the 12th is before the period, the 17th after it.
        assertThat(accounts.balance(actifId, JAN_13, JAN_15)).isEqualTo(Amount.of("900.00", CHF));
    }

    @Test
    public void bothDaysOfAPeriodAreIncluded() {
        // 400 on the 15th + 500 on the 17th: each sits on one end of the period.
        assertThat(accounts.balance(actifId, JAN_15, JAN_17)).isEqualTo(Amount.of("900.00", CHF));
        assertThat(accounts.balance(actifId, JAN_17, JAN_17)).isEqualTo(Amount.of("500.00", CHF));
    }

    @Test
    public void incomeOfAPeriodKeepsTheSignOfTheBook() {
        // Income is a credit, stored below zero; an income statement shows this figure negated.
        assertThat(accounts.totalAmount(revenusId, JAN_13, JAN_15)).isEqualTo(Amount.of("-900.00", CHF));
    }

    @Test
    public void aPeriodWithoutEntriesIsZeroInTheCurrencyOfTheAccount() {
        assertThat(accounts.balance(actifId, FEB_1, FEB_28)).isEqualTo(Amount.zero(CHF));
        assertThat(accounts.totalAmount(actifId, FEB_1, FEB_28)).isEqualTo(Amount.zero(CHF));
    }

    @Test
    public void aMissingDateLeavesThatEndOfThePeriodOpen() {
        // No start: 100 + 200 + 300 + 400, the same as the form that takes the end date alone.
        assertThat(accounts.balance(actifId, null, JAN_15))
                .isEqualTo(accounts.balance(actifId, JAN_15))
                .isEqualTo(Amount.of("1000.00", CHF));
        // No end: 400 + 500.
        assertThat(accounts.balance(actifId, JAN_15, null)).isEqualTo(Amount.of("900.00", CHF));
    }

    @Test
    public void totalOfAPeriodRollsUpTheAccountsBelow() {
        WritableAccStore writable = AccStore.loadWritable(book);
        AccountService service = AccountService.create(writable, "Root Account");
        String bankId = writable.newId();
        writable.addAccount(
                Account.of(bankId, "Bank", AccountType.BANK).withCommodity(CHF).withParent(actifId));
        post(writable, LocalDate.of(2026, 2, 10), bankId, "250.00");
        post(writable, LocalDate.of(2026, 3, 10), bankId, "70.00");

        // February holds one entry of the account below; Actif's own are in January, the other one in March.
        assertThat(service.totalAmount(actifId, FEB_1, FEB_28)).isEqualTo(Amount.of("250.00", CHF));
        assertThat(service.totalBalance(actifId, FEB_1, FEB_28).value(CHF)).isEqualByComparingTo("250.00");
        assertThat(service.balance(actifId, FEB_1, FEB_28)).isEqualTo(Amount.zero(CHF));
    }

    @Test
    public void aPeriodThatEndsBeforeItStartsIsRefused() {
        assertThatThrownBy(() -> accounts.balance(actifId, JAN_15, JAN_13))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("2026-01-15")
                .hasMessageContaining("2026-01-13");
        assertThatThrownBy(() -> accounts.totalAmount(actifId, JAN_15, JAN_13))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> accounts.totalBalance(actifId, JAN_15, JAN_13))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.splitsForAccount(actifId, JAN_15, JAN_13))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("2026-01-15")
                .hasMessageContaining("2026-01-13");
    }

    @Test
    public void splitsOfAPeriodAreTheOnesOfTheAccountPostedInside() {
        List<Split> splits = store.splitsForAccount(actifId, JAN_13, JAN_15);

        assertThat(splits).extracting(Split::datePosted).containsExactly(JAN_13, JAN_14, JAN_15);
        assertThat(splits).extracting(Split::accountId).containsOnly(actifId);
    }

    @Test
    public void splitsOfAPeriodWithoutEntriesAreAnEmptyList() {
        assertThat(store.splitsForAccount(actifId, FEB_1, FEB_28)).isEmpty();
    }

    /** Posts the amount into the account, with its other side on {@code Revenus}. */
    private void post(WritableAccStore writable, LocalDate date, String accountId, String amount) {
        String transactionId = writable.newId();
        BigDecimal posted = new BigDecimal(amount);
        writable.addTransaction(Transaction.of(
                transactionId,
                CHF,
                date,
                "period test",
                List.of(
                        Split.of(writable.newId(), transactionId, accountId, date, posted),
                        Split.of(writable.newId(), transactionId, revenusId, date, posted.negate()))));
    }
}
