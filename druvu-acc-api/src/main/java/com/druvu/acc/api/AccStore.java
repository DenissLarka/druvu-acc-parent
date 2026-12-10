package com.druvu.acc.api;

import com.druvu.acc.api.entity.Account;
import com.druvu.acc.api.entity.BillTerm;
import com.druvu.acc.api.entity.CommodityId;
import com.druvu.acc.api.entity.Customer;
import com.druvu.acc.api.entity.Employee;
import com.druvu.acc.api.entity.Entry;
import com.druvu.acc.api.entity.Invoice;
import com.druvu.acc.api.entity.Job;
import com.druvu.acc.api.entity.Lot;
import com.druvu.acc.api.entity.Order;
import com.druvu.acc.api.entity.Price;
import com.druvu.acc.api.entity.Split;
import com.druvu.acc.api.entity.TaxTable;
import com.druvu.acc.api.entity.Transaction;
import com.druvu.acc.api.entity.Vendor;
import com.druvu.lib.loader.ComponentLoader;
import com.druvu.lib.loader.Dependencies;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Interface representing an abstraction of storing account entities to underlying backend storage.
 *
 * <p>This is the main entry point for working with accounting data. Implementations may use different backends (XML
 * files, SQL databases, etc.).
 *
 * @author Deniss Larka <br>
 *     on 11 Jan 2026
 */
public interface AccStore {

    // ========== Loading ==========

    /**
     * Loads a store from the given file, auto-discovering the format implementation via ServiceLoader.
     *
     * @param path path to the file to load
     * @return the loaded store
     */
    static AccStore load(Path path) {
        return ComponentLoader.load(AccStore.class, Dependencies.of(Path.class, path));
    }

    /**
     * Loads a store and returns it as a {@link WritableAccStore} for mutation and saving.
     *
     * @param path path to the file to load
     * @return the loaded store, supporting mutation and {@link WritableAccStore#save}
     * @throws UnsupportedOperationException if the discovered implementation does not support writing
     */
    static WritableAccStore loadWritable(Path path) {
        return asWritable(load(path));
    }

    /**
     * Creates a new, empty book: one root account, the given currency, and nothing else. No existing file is needed -
     * this is the starting point for a book built entirely in code.
     *
     * <p>The currency is required rather than defaulted because a book without one is a trap: every account and
     * transaction must be denominated in a commodity the book defines. Further currencies can be added with
     * {@link WritableAccStore#addCommodity}.
     *
     * @param bookCurrency the book's currency, e.g. {@link com.druvu.acc.api.entity.CommodityId#CHF}
     * @return a writable store holding the empty book; call {@link WritableAccStore#save} to persist it
     * @throws IllegalArgumentException if the commodity is not a currency, or is a currency ISO 4217 defines no
     *     fraction for
     */
    static WritableAccStore newBook(CommodityId bookCurrency) {
        return asWritable(ComponentLoader.load(AccStore.class, Dependencies.of(CommodityId.class, bookCurrency)));
    }

    private static WritableAccStore asWritable(AccStore store) {
        if (store instanceof WritableAccStore writable) {
            return writable;
        }
        throw new UnsupportedOperationException(
                "Loaded store does not support writing: " + store.getClass().getName());
    }

    // ========== Book Metadata ==========

    /** @return the book/store ID */
    String id();

    // ========== Commodities ==========

    /** @return all commodity IDs (currencies, stocks, etc.) defined in this store */
    List<CommodityId> commodities();

    // ========== Prices ==========

    /** @return all price quotes in this store */
    List<Price> prices();

    // ========== Business parties ==========

    /** @return all customers */
    List<Customer> customers();

    /**
     * Finds a customer by its ID.
     *
     * @param id the customer ID
     * @return the customer, if present
     */
    Optional<Customer> customerById(String id);

    /** @return all vendors */
    List<Vendor> vendors();

    /**
     * Finds a vendor by its ID.
     *
     * @param id the vendor ID
     * @return the vendor, if present
     */
    Optional<Vendor> vendorById(String id);

    /** @return all employees */
    List<Employee> employees();

    /**
     * Finds an employee by its ID.
     *
     * @param id the employee ID
     * @return the employee, if present
     */
    Optional<Employee> employeeById(String id);

    /**
     * All tax tables, including the invisible frozen versions GnuCash keeps so old documents retain their rates - a
     * document may reference one of those by ID.
     *
     * @return all tax tables
     */
    List<TaxTable> taxTables();

    /**
     * Finds a tax table by its ID.
     *
     * @param id the tax table ID
     * @return the tax table, if present
     */
    Optional<TaxTable> taxTableById(String id);

    /** @return all billing terms */
    List<BillTerm> billTerms();

    /**
     * Finds a billing term by its ID.
     *
     * @param id the billing term ID
     * @return the billing term, if present
     */
    Optional<BillTerm> billTermById(String id);

    /** @return all jobs */
    List<Job> jobs();

    /**
     * Finds a job by its ID.
     *
     * @param id the job ID
     * @return the job, if present
     */
    Optional<Job> jobById(String id);

    /** @return all orders */
    List<Order> orders();

    /**
     * Finds an order by its ID.
     *
     * @param id the order ID
     * @return the order, if present
     */
    Optional<Order> orderById(String id);

    /** @return all invoice-family documents: customer invoices, vendor bills, employee expense vouchers */
    List<Invoice> invoices();

    /**
     * Finds an invoice-family document by its ID.
     *
     * @param id the document ID
     * @return the document, if present
     */
    Optional<Invoice> invoiceById(String id);

    /** @return all document lines */
    List<Entry> entries();

    /**
     * Finds an entry by its ID.
     *
     * @param id the entry ID
     * @return the entry, if present
     */
    Optional<Entry> entryById(String id);

    /**
     * The lines of one document, whichever side of the entry points at it.
     *
     * @param invoiceId the document ID - an invoice, bill or voucher
     * @return its entries
     */
    List<Entry> entriesForInvoice(String invoiceId);

    /**
     * The document a ledger transaction came from - the reverse of GnuCash's posting.
     *
     * <p>Posting transactions only, by design: a payment did not come from a document, and one payment can settle
     * several. To see what a payment settled, follow its receivable split to its lot with {@link #lotForSplit} and
     * match the lot against {@link Invoice.Posting#lotId()}.
     *
     * @param transactionId the transaction ID
     * @return the document whose posting created that transaction, if any
     */
    Optional<Invoice> invoiceForTransaction(String transactionId);

    /**
     * The customer behind a document, following the job indirection: an invoice owned by a job resolves through the job
     * to its customer. Empty for vendor bills and employee vouchers.
     *
     * @param invoiceId the document ID
     * @return the customer the document ultimately bills, if it bills one
     */
    Optional<Customer> customerForInvoice(String invoiceId);

    /**
     * The customer behind a ledger transaction - a posted invoice or a payment.
     *
     * <p>For a posting transaction this is {@link #invoiceForTransaction(String)} chained with
     * {@link #customerForInvoice(String)}. For a payment it follows GnuCash's own rule: the payment's receivable split
     * belongs to a lot, and the lot names either the invoice it settles or, for a payment applied to no invoice yet,
     * the customer directly. The job indirection is followed in both cases.
     *
     * @param transactionId the transaction ID
     * @return the customer, when the transaction posted a customer invoice or paid one
     */
    Optional<Customer> customerForTransaction(String transactionId);

    // ========== Validation ==========

    /**
     * Checks the book's structure and reports what is wrong with it.
     *
     * <p>Reading is deliberately tolerant - a damaged book still loads, because inspecting or repairing one is a
     * legitimate reason to reach for this library. This method is how a caller asks the question explicitly. Writing is
     * strict by contrast: {@link WritableAccStore#save} refuses to emit a book that fails these checks.
     *
     * <p>Structural problems only - a dangling parent, a second root, a split pointing at an account that is not there,
     * a commodity the book never declares. Accounting rules are not checked: whether a transaction's splits sum to zero
     * is the caller's business.
     *
     * @return one description per problem found, empty if the book is structurally sound
     */
    List<String> validate();

    // ========== Accounts ==========

    /** @return all accounts */
    List<Account> accounts();

    /** @return root accounts (accounts without parent) */
    List<Account> rootAccounts();

    /**
     * Finds an account by its ID.
     *
     * @param id the account ID
     * @return the account if found
     */
    Optional<Account> accountById(String id);

    /**
     * Finds an account by its full name, starting at the root account.
     *
     * <p>The path names every level from the root down, e.g. {@code "Root Account:Assets:Bank:Checking"}. GnuCash
     * displays full names without the root; {@link com.druvu.acc.api.service.AccountService#accountByName} takes that
     * form when the service is created with the root account's name.
     *
     * @param qualifiedName the colon-separated path from the root account, e.g. "Root Account:Assets:Bank:Checking"
     * @return the account if found
     */
    Optional<Account> accountByName(String qualifiedName);

    /**
     * Fetches the IDs of child accounts for a given account.
     *
     * @param accountId the parent account ID
     * @return list of child account IDs (empty if no children)
     */
    List<String> fetchChildIds(String accountId);

    // ========== Transactions ==========

    /** @return all transactions sorted by date */
    List<Transaction> transactions();

    /**
     * Finds a transaction by its ID.
     *
     * @param id the transaction ID
     * @return the transaction if found
     */
    Optional<Transaction> transactionById(String id);

    /**
     * Gets transactions in a date range.
     *
     * @param from start date (inclusive)
     * @param to end date (inclusive)
     * @return transactions in the range
     */
    List<Transaction> transactions(LocalDate from, LocalDate to);

    /**
     * Gets all transactions affecting a specific account.
     *
     * @param accountId the account ID
     * @return transactions affecting the account
     */
    List<Transaction> transactionsForAccount(String accountId);

    // ========== Splits ==========

    /**
     * Gets all splits for a specific account.
     *
     * @param accountId the account ID
     * @return splits affecting the account
     */
    List<Split> splitsForAccount(String accountId);

    /**
     * Gets the splits of an account that were posted in a period.
     *
     * @param accountId the account ID
     * @param from first day of the period (inclusive)
     * @param to last day of the period (inclusive)
     * @return the account's splits posted in the period, ordered by date
     * @throws IllegalArgumentException if {@code from} is after {@code to}
     */
    List<Split> splitsForAccount(String accountId, LocalDate from, LocalDate to);

    // ========== Lots ==========

    /**
     * The lots of an account - the named groups its splits are sorted into. On a receivable or payable account a lot
     * pairs a document's posting with the payments that settle it; on a securities account it ties a purchase to the
     * sales that consume it.
     *
     * @param accountId the account ID
     * @return the account's lots, empty when it has none (or does not exist)
     */
    List<Lot> lots(String accountId);

    /**
     * Finds a lot by its ID - for instance the one a posted document names in {@link Invoice.Posting#lotId()}.
     *
     * @param lotId the lot ID
     * @return the lot, if present
     */
    Optional<Lot> lotById(String lotId);

    /**
     * The lot a split belongs to.
     *
     * @param splitId the split ID
     * @return the lot, when the split is in one
     */
    Optional<Lot> lotForSplit(String splitId);

    /**
     * The splits that belong to a lot. Their values sum to zero exactly when the lot is settled - a paid invoice, a
     * fully sold purchase - which is the only record GnuCash keeps of that.
     *
     * @param lotId the lot ID
     * @return the member splits, empty when the lot has none (or does not exist)
     */
    List<Split> splitsInLot(String lotId);
}
