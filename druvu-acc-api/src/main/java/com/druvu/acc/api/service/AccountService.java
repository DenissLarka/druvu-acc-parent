package com.druvu.acc.api.service;

import com.druvu.acc.api.AccStore;
import com.druvu.acc.api.entity.Account;
import com.druvu.acc.api.entity.Amount;
import com.druvu.acc.api.entity.CommodityId;
import com.druvu.acc.api.entity.MultiAmount;
import com.druvu.acc.api.entity.Split;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.NonNull;

/**
 * Business logic for account operations.
 *
 * @author : Deniss Larka on 14 Jan 2026
 */
@AllArgsConstructor
public class AccountService {

    private final AccStore store;
    private final String rootAccountName;

    public static AccountService create(AccStore store) {
        return create(store, null);
    }

    public static AccountService create(AccStore store, String rootAccountName) {
        return new AccountService(store, rootAccountName);
    }

    /**
     * Finds an account by its full name as GnuCash displays it, e.g. {@code "Assets:Bank:Checking"}, when the service
     * was created with the root account's name; without one the path must start at the root account, as for
     * {@link AccStore#accountByName}.
     *
     * @param accountName the colon-separated account path
     * @return the account
     * @throws IllegalArgumentException if no account has that path
     */
    public Account accountByName(String accountName) {
        final Optional<Account> accAccountOpt = rootAccountName == null
                ? store.accountByName(accountName)
                : store.accountByName(rootAccountName + ':' + accountName);
        return accAccountOpt.orElseThrow(() -> new IllegalArgumentException("Account not found: " + accountName));
    }

    /**
     * Balance of this account alone, in the account's own commodity.
     *
     * <p>Sub-accounts are <em>not</em> included - this is the "Balance" column of the GnuCash account tree. For the
     * "Total" column, which rolls sub-accounts up, use {@link #totalBalance(String)}.
     *
     * @param accountId the account ID
     * @return the summed quantity of the account's own splits, carrying its commodity
     */
    public Amount balance(String accountId) {
        return balance(accountId, null);
    }

    /**
     * Balance of this account alone as of a date, in the account's own commodity.
     *
     * @param accountId the account ID
     * @param toDate include splits posted on or before this date; {@code null} for all splits
     * @return the summed quantity of the account's own splits, carrying its commodity
     * @throws IllegalArgumentException if no account has that ID
     * @throws IllegalStateException if the account declares no commodity, so the quantity cannot be named
     * @see #balance(String)
     */
    public Amount balance(@NonNull String accountId, LocalDate toDate) {
        return balance(accountId, null, toDate);
    }

    /**
     * What was posted to this account alone between two dates, in the account's own commodity.
     *
     * <p>This is the figure an income statement shows for an income or expense account: the entries of one period, not
     * the balance carried since the book began. Both days are included.
     *
     * @param accountId the account ID
     * @param fromDate include splits posted on or after this date; {@code null} to start at the first split
     * @param toDate include splits posted on or before this date; {@code null} to run to the last split
     * @return the summed quantity of the account's own splits posted in the period, carrying its commodity
     * @throws IllegalArgumentException if no account has that ID, or if {@code fromDate} is after {@code toDate}
     * @throws IllegalStateException if the account declares no commodity, so the quantity cannot be named
     * @see #balance(String, LocalDate)
     */
    public Amount balance(@NonNull String accountId, LocalDate fromDate, LocalDate toDate) {
        requireStartNotAfterEnd(fromDate, toDate);
        final Account account = store.accountById(accountId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found: " + accountId));
        final CommodityId commodity = account.commodity()
                .orElseThrow(() -> new IllegalStateException(
                        "Account declares no commodity, its balance cannot be named: " + accountId));
        return new Amount(sumSplits(store.splitsForAccount(accountId), fromDate, toDate), commodity);
    }

    /**
     * Subtree total for a book that uses a single commodity - which most books do.
     *
     * <p>The comfortable form of {@link #totalBalance(String)}: it hands back an {@link Amount} directly instead of
     * making every caller unwrap a {@link MultiAmount} they know holds one thing. If the subtree turns out to mix
     * commodities the assumption was wrong, and this says so rather than quietly reporting one of them.
     *
     * @param accountId the account ID at the root of the subtree
     * @return the subtree total, in the single commodity it is held in
     * @throws IllegalStateException if the subtree holds no commodity or more than one
     */
    public Amount totalAmount(String accountId) {
        return totalAmount(accountId, null);
    }

    /**
     * Subtree total as of a date, for a book that uses a single commodity.
     *
     * @param accountId the account ID at the root of the subtree
     * @param toDate include splits posted on or before this date; {@code null} for all splits
     * @return the subtree total, in the single commodity it is held in
     * @throws IllegalStateException if the subtree holds no commodity or more than one
     * @see #totalAmount(String)
     */
    public Amount totalAmount(String accountId, LocalDate toDate) {
        return totalAmount(accountId, null, toDate);
    }

    /**
     * What was posted to this account and every account below it between two dates, for a book that uses a single
     * commodity - a year's income or expenses, as an income statement shows them. Both days are included.
     *
     * @param accountId the account ID at the root of the subtree
     * @param fromDate include splits posted on or after this date; {@code null} to start at the first split
     * @param toDate include splits posted on or before this date; {@code null} to run to the last split
     * @return the subtree's sum for the period, in the single commodity it is held in
     * @throws IllegalArgumentException if {@code fromDate} is after {@code toDate}
     * @throws IllegalStateException if the subtree holds no commodity or more than one
     * @see #totalAmount(String, LocalDate)
     */
    public Amount totalAmount(String accountId, LocalDate fromDate, LocalDate toDate) {
        final MultiAmount total = totalBalance(accountId, fromDate, toDate);
        return total.single()
                .orElseThrow(() -> new IllegalStateException("Subtree of account " + accountId + " holds "
                        + (total.isEmpty() ? "no commodity" : total.toString())
                        + "; use totalBalance(...) for a subtree that mixes commodities"));
    }

    /**
     * Balance of this account and every account below it - the "Total" column of the GnuCash account tree.
     *
     * <p>A subtree may hold several commodities (a EUR account and a NASDAQ/AAPL account under one parent), so the
     * result is a {@link MultiAmount} carrying one figure per commodity. Nothing is converted: no exchange rate is
     * applied and no commodity is dropped. Callers needing a single number convert the parts themselves, typically via
     * {@link AccStore#prices()}.
     *
     * @param accountId the account ID at the root of the subtree
     * @return the summed quantities of this account and all its descendants, per commodity
     */
    public MultiAmount totalBalance(String accountId) {
        return totalBalance(accountId, null);
    }

    /**
     * Balance of this account and every account below it, as of a date.
     *
     * @param accountId the account ID at the root of the subtree
     * @param toDate include splits posted on or before this date; {@code null} for all splits
     * @return the summed quantities of this account and all its descendants, per commodity
     * @throws IllegalStateException if an account carrying splits declares no commodity, which would mean silently
     *     dropping its quantities from the total
     * @see #totalBalance(String)
     */
    public MultiAmount totalBalance(@NonNull String accountId, LocalDate toDate) {
        return totalBalance(accountId, null, toDate);
    }

    /**
     * What was posted to this account and every account below it between two dates, per commodity. Both days are
     * included.
     *
     * @param accountId the account ID at the root of the subtree
     * @param fromDate include splits posted on or after this date; {@code null} to start at the first split
     * @param toDate include splits posted on or before this date; {@code null} to run to the last split
     * @return the summed quantities posted in the period to this account and all its descendants, per commodity
     * @throws IllegalArgumentException if {@code fromDate} is after {@code toDate}
     * @throws IllegalStateException if an account carrying splits declares no commodity, which would mean silently
     *     dropping its quantities from the total
     * @see #totalBalance(String, LocalDate)
     */
    public MultiAmount totalBalance(@NonNull String accountId, LocalDate fromDate, LocalDate toDate) {
        requireStartNotAfterEnd(fromDate, toDate);
        MultiAmount total = MultiAmount.empty();
        // Iterative walk with a visited guard: a malformed book can contain a parent cycle, and a
        // recursive walk would blow the stack instead of reporting anything useful.
        final Set<String> visited = new HashSet<>();
        final Deque<String> pending = new ArrayDeque<>();
        pending.push(accountId);

        while (!pending.isEmpty()) {
            final String currentId = pending.pop();
            if (!visited.add(currentId)) {
                continue;
            }
            total = ownAmount(currentId, fromDate, toDate).map(total::plus).orElse(total);
            store.fetchChildIds(currentId).forEach(pending::push);
        }
        return total;
    }

    /**
     * One account's own balance. A single account holds exactly one commodity, so the result is an {@link Amount}, not
     * a {@link MultiAmount} - only a subtree can span several. Empty when the account declares no commodity at all,
     * which a root legitimately may.
     */
    private Optional<Amount> ownAmount(String accountId, LocalDate fromDate, LocalDate toDate) {
        final List<Split> splits = store.splitsForAccount(accountId);
        final Optional<CommodityId> commodity = store.accountById(accountId).flatMap(Account::commodity);

        if (commodity.isEmpty()) {
            // Root and placeholder-like accounts legitimately have no commodity, but then they carry
            // no splits either. Splits without a commodity are a broken book - say so rather than
            // dropping money out of the total.
            if (!splits.isEmpty()) {
                throw new IllegalStateException(
                        "Account has splits but declares no commodity, cannot be totalled: " + accountId);
            }
            return Optional.empty();
        }
        return Optional.of(new Amount(sumSplits(splits, fromDate, toDate), commodity.get()));
    }

    /** Sums the splits posted from {@code fromDate} to {@code toDate}, both included; a {@code null} end is open. */
    private static BigDecimal sumSplits(List<Split> splits, LocalDate fromDate, LocalDate toDate) {
        return splits.stream()
                .filter(split -> fromDate == null || !split.datePosted().isBefore(fromDate))
                .filter(split -> toDate == null || !split.datePosted().isAfter(toDate))
                .map(Split::quantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** A period that ends before it starts is a caller's mistake, and an empty sum would hide it. */
    private static void requireStartNotAfterEnd(LocalDate fromDate, LocalDate toDate) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("The period starts on " + fromDate + ", after it ends on " + toDate);
        }
    }
}
