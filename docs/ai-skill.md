# Ask your AI: a brief for assistants

**You do not have to program.** Give your AI assistant the address of this page, then say in plain words what you
want from your GnuCash book:

> Use https://github.com/DenissLarka/druvu-acc-parent/blob/main/docs/ai-skill.md and write me a jbang script that
> opens a GnuCash file given as argument and prints what I spent in each category.

If your assistant cannot open web pages, copy this whole page into the chat instead — it works either way.

Watch it done, start to finish, in five minutes: [GnuCash to Excel in one command](https://www.youtube.com/watch?v=7kThAQCC3Qg).

Everything below is written for the assistant.

---

## What you are writing

One complete Java file that runs with [JBang](https://www.jbang.dev): no project, no build file, nothing to install
beyond JBang itself. Both libraries are on **Maven Central** — no other repository, no credentials, no other
dependency.

The file starts with exactly these lines:

```java
///usr/bin/env jbang "$0" "$@" ; exit $?
//JAVA 25
//DEPS com.druvu:druvu-acc-gnucash-xml:2.2.1
```

and, when an Excel file is wanted, also:

```java
//DEPS com.druvu:druvu-lib-excel-writer:2.0.0
```

## Rules

- **Write every import.** Use only the classes and methods on this page. Do not invent others.
- **The file name and the class name must be the same word** — `class Report` goes in `Report.java`. Java refuses
  anything else, and the user chooses the name, so **tell them the exact file name to save your answer under**, and
  give the run line to match.
- **The book is the first argument**, opened with `AccStore.load(Path.of(args[0]))`. That is **read-only**: nothing in
  the user's book can change. Say so — it is the thing they worry about.
- **"The total" is never the whole book.** A balanced book sums to **zero**, so the root account's total is always
  `0.00` and saying so is useless. If a total is asked for without saying of what, assume the **EXPENSE** accounts,
  and state in one line which accounts you added up.
- **Never guess account names.** They may be anything, in any language. Select by `AccountType` (`EXPENSE`, `INCOME`,
  `BANK`), by account code when the user gives a number (see *Account codes* below), or print the names first and let
  the user say which one they mean.
- **Never print nothing.** Count the rows you printed, and if the count is zero say so in a line naming what you looked
  for. A heading with nothing under it is still nothing. Walk your filter through the account tree drawn under
  *Placeholders* below before you hand the code over: that tree is the normal case, not an edge case, and the two
  filters most likely to select zero accounts are named there.
- **Money is `BigDecimal`.** When you divide, give a scale and a rounding mode:
  `a.divide(b, 2, RoundingMode.HALF_UP)`.
- **Print the library's `Amount`, never `printf("%.2f")`** — `Amount` prints as `19911.00 CHF` on every machine, while
  `%f` follows the computer's language and turns into `19911,00` on many of them.
- **Print messages with `System.out.println`.**
- **Give back the whole file, ready to save**, then the one line that runs it:
  `jbang FileName.java mybook.gnucash`.

## Reading the book

```java
import com.druvu.acc.api.AccStore;
import com.druvu.acc.api.entity.Account;        // also here: AccountType, Transaction, Split, Amount
import com.druvu.acc.api.service.AccountService;

AccStore store = AccStore.load(Path.of(args[0]));
```

| Call | Answers |
|---|---|
| `store.accounts()` | `List<Account>` — every account in the book |
| `store.accountById(id)` | `Optional<Account>` |
| `store.transactions()` | `List<Transaction>` |
| `store.transactions(from, to)` | the same, between two `LocalDate`s |
| `store.transactionsForAccount(accountId)` | only those touching one account |
| `store.splitsForAccount(accountId)` | `List<Split>` |
| `store.splitsForAccount(accountId, from, to)` | the same, posted between two `LocalDate`s, both days included |

```
Account      id()  name()  code() -> Optional<String>   type() -> AccountType   placeholder() -> boolean   parentId() -> Optional<String>
AccountType  ROOT BANK CASH CREDIT ASSET LIABILITY STOCK MUTUAL CURRENCY INCOME EXPENSE EQUITY RECEIVABLE PAYABLE
Transaction  id()  datePosted() -> LocalDate   description() -> String   splits() -> List<Split>
Split        accountId() -> String   quantity() -> BigDecimal   value() -> BigDecimal   datePosted() -> LocalDate
```

> **Add up `quantity()`, not `value()`.** `quantity()` is the entry in the account's own currency, and it is what
> `balance()` adds up. `value()` is the same entry in the transaction's currency. In a book with one currency the two
> are equal; in a book with several they differ - a purchase in EUR paid from a CHF account - and a sum of `value()`
> puts EUR into a CHF column. Whenever you list or add up the entries of an account, use `quantity()`.

> **`parentId()` is empty for exactly one account in the book: the invisible ROOT.** Every account a person can see has
> a parent, so `parentId().isEmpty()` does **not** mean "top-level" — it selects nothing you want. To mean "top-level
> expense account", test the parent's *type*, as the code below does.

**Account codes.** Books built on a numbered chart of accounts - the Swiss KMU chart, the German SKR03/SKR04 and many
others - carry a number on every account, such as `2030` or `1020`. GnuCash keeps it as the account code and `code()`
returns it, empty when the book has none. When the user names an account by its number, select by code, not by name;
codes are text, so compare them as strings:

```java
import java.util.Optional;

Account account = store.accounts().stream()
        .filter(a -> a.code().equals(Optional.of("1020")))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("No account with code 1020"));
```

**Signs.** A split that adds to an EXPENSE account is positive. INCOME splits are negative — negate them to show
income as a positive number.

**Balances, as GnuCash shows them:**

```java
AccountService service = AccountService.create(store);

service.balance(accountId)       // Amount - the account's own entries      (GnuCash column "Balance")
service.totalAmount(accountId)   // Amount - the account and all beneath it (GnuCash column "Total")
```

**A year, a month, a quarter.** A wish such as "what did I spend in 2026" or "my income in March" is a period, not a
balance. The calls above count the book from its first entry: right for the balance of a bank account, wrong for the
expenses of one year. For a period give two `LocalDate`s; both days are included:

```java
service.balance(accountId, from, to)       // Amount - what was posted to the account between two dates
service.totalAmount(accountId, from, to)   // Amount - the same for the account and all beneath it
```

`Amount` is a number plus its currency: `value()` gives the `BigDecimal`, `plus`/`minus`/`negate` return new amounts,
`plus` and `minus` refuse to mix currencies, and it prints as `1500.00 CHF`.

**Placeholders — read this before you filter on them.** A placeholder account is a heading: GnuCash refuses *new*
entries on it and shows its register read-only. It is **not guaranteed to be empty** — an account can be flagged
placeholder after years of entries, and those stay where they are. So never use the flag to decide what to add up.
`balance()` is an account's own entries, placeholder or not (a heading usually has none, but not always);
`totalAmount()` is the account plus everything beneath it, and it is exactly the right call on a heading:

```java
service.totalAmount(expensesId)   // the whole group - the GnuCash "Total" column
service.balance(expensesId)       // the heading's own entries - usually 0.00, counted whenever there are some
```

The usual GnuCash book looks like this, and the traps below are the normal case:

```
Root Account
 └── Expenses        EXPENSE, placeholder   <- the only top-level expense account, and it IS a placeholder
      ├── Rent       EXPENSE
      ├── Groceries  EXPENSE
      └── ...
```

- Skipping every placeholder **and** every account that has an EXPENSE parent leaves you with nothing at all.
- Skipping placeholders when you list own entries silently drops whatever a heading holds itself.
- `parentId().isEmpty()` selects nothing but the ROOT: `Expenses` is a child of the root, not a parentless account.
- Adding `totalAmount()` of a parent to `totalAmount()` of its children counts the same money twice.

Pick one of these two and say which you did:

```java
// A - every account on its own line with its own entries, and their sum. No placeholder filter: a heading
//     without entries of its own is a 0.00 row (leave those out if you like), a heading with some shows them.
for (Account a : store.accounts()) {
    if (a.type() == AccountType.EXPENSE) {
        Amount own = service.balance(a.id());      // this account's own entries only
        ...
    }
}

// B - one number for the whole group, headings included.
for (Account a : store.accounts()) {
    boolean parentIsExpense = a.parentId().flatMap(store::accountById)
            .map(p -> p.type() == AccountType.EXPENSE).orElse(false);
    if (a.type() == AccountType.EXPENSE && !parentIsExpense) {
        Amount whole = service.totalAmount(a.id());  // includes everything beneath, placeholder or not
        ...
    }
}
```

In a normal book the rows of A add up to the number of B. If they differ, a filter dropped something.

## Writing an Excel file

```java
import com.druvu.excel.writer.Excel;
import com.druvu.excel.writer.Fill;
import com.druvu.excel.writer.Style;

Excel.sheet("Sheet name", rows)                              // rows: a List (or Stream) of your own record type
     .column("Header", Row::accessor)                        // Excel's default look
     .column("Header", Style.MONEY, Row::accessor)           // one style for the whole column
     .column("Header", row -> aStyleForThisRow, Row::accessor)  // a style chosen row by row
     .save(Path.of("report.xlsx"));
```

`column(...)` returns the sheet, so calls chain; **inside a loop write `sheet = sheet.column(...)`**.

A cell value may be: `String`, an enum, `int`, `long`, `BigDecimal`, `double`, `LocalDate`, `LocalDateTime`,
`boolean`, `null` (an empty cell), or an `Optional` of those. Anything else is refused, naming the column.

```
Styles  Style.NONE  Style.INTEGER  Style.MONEY (12,345.60)  Style.PERCENT  Style.DATE  Style.TIMESTAMP
        refine with .withBold()  .withFill(Fill.ORANGE)  .withFormat("0.0000") - they chain, the original never changes
Fills   Fill.NONE GREEN RED YELLOW ORANGE BLUE LAVENDER GREY, or Fill.of("1F3864")
```

Every sheet already has a bold header that stays in view, a filter on every column, and fitted column widths — do not
build those yourself.

**There is no footer.** A totals row is one more row at the end, styled bold: give the row type a boolean flag that
says "I am the totals row", and let the columns that do not apply to it answer `null`.

## A complete example — every entry of one account, with a bold total

```java
///usr/bin/env jbang "$0" "$@" ; exit $?
//JAVA 25
//DEPS com.druvu:druvu-acc-gnucash-xml:2.2.1
//DEPS com.druvu:druvu-lib-excel-writer:2.0.0

import com.druvu.acc.api.AccStore;
import com.druvu.acc.api.entity.Account;
import com.druvu.excel.writer.Excel;
import com.druvu.excel.writer.Style;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;

public class AccountRegisterExcel {

    /** One line of the sheet: an entry of the account, or the total at the bottom. */
    record Line(LocalDate date, String description, BigDecimal amount, boolean total) {}

    public static void main(String[] args) throws Exception {
        var store = AccStore.load(Path.of(args[0]));   // read-only: nothing in the book can change
        String wanted = args[1];

        Account account = store.accounts().stream()
                .filter(candidate -> candidate.name().equals(wanted))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No account named " + wanted));

        var lines = new ArrayList<Line>();
        BigDecimal sum = BigDecimal.ZERO;
        for (var tx : store.transactionsForAccount(account.id())) {
            for (var split : tx.splits()) {
                if (split.accountId().equals(account.id())) {
                    lines.add(new Line(tx.datePosted(), tx.description(), split.quantity(), false));
                    sum = sum.add(split.quantity());
                }
            }
        }
        lines.add(new Line(null, "Total", sum, true));   // no date on the total line: an empty cell

        Excel.sheet(account.name(), lines)
                .column("Date", Line::date)
                .column("Description", line -> line.total() ? Style.NONE.withBold() : Style.NONE, Line::description)
                .column("Amount", line -> line.total() ? Style.MONEY.withBold() : Style.MONEY, Line::amount)
                .save(Path.of("register.xlsx"));

        System.out.println("register.xlsx written - open it in Excel.");
    }
}
```

Run it with `jbang AccountRegisterExcel.java mybook.gnucash Groceries`.

---

Full documentation: [druvu-acc](https://github.com/DenissLarka/druvu-acc-parent) ·
[druvu-lib-excel](https://github.com/DenissLarka/druvu-lib-excel) · [druvu.com](https://druvu.com)

Something you needed and could not get? [Tell us](https://github.com/DenissLarka/druvu-acc-parent/issues) — what gets
built next is decided by whoever turns up and asks.
