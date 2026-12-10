package com.druvu.acc.test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.druvu.acc.api.AccStore;
import com.druvu.acc.api.WritableAccStore;
import com.druvu.acc.api.entity.Account;
import com.druvu.acc.api.entity.AccountType;
import com.druvu.acc.api.entity.CommodityId;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

/**
 * Covers what {@code save} does with a book that GnuCash has open.
 *
 * <p>GnuCash keeps a lock file beside an open book, named like the book plus {@code .LCK}. It never reads the book
 * again while it is open and writes the whole file at its next save, so a save in between would be lost.
 */
public class SaveLockTest {

    /** The folders the tests made; each is deleted after its test. */
    private final List<Path> folders = new ArrayList<>();

    @AfterMethod
    public void deleteTheFolders() throws IOException {
        for (Path folder : folders) {
            try (var files = Files.list(folder)) {
                for (Path file : files.toList()) {
                    Files.delete(file);
                }
            }
            Files.delete(folder);
        }
        folders.clear();
    }

    @Test
    public void saveRefusesABookThatGnucashHasOpenAndLeavesItUntouched() throws IOException {
        Path book = bookInItsOwnFolder();
        Files.createFile(lockOf(book));
        byte[] bookBefore = Files.readAllBytes(book);
        WritableAccStore store = withOneMoreAccount(book);

        assertThatThrownBy(() -> store.save(book))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("GnuCash has this book open")
                .hasMessageContaining("household.gnucash.LCK");

        assertThat(Files.readAllBytes(book)).isEqualTo(bookBefore);
    }

    @Test
    public void saveWritesABookThatHasNoLockBesideIt() throws IOException {
        Path book = bookInItsOwnFolder();

        withOneMoreAccount(book).save(book);

        assertThat(AccStore.load(book).accounts()).extracting(Account::name).contains("Savings");
    }

    @Test
    public void theLockOfOneBookDoesNotStopASaveUnderAnotherName() throws IOException {
        Path book = bookInItsOwnFolder();
        Files.createFile(lockOf(book));
        Path copy = book.resolveSibling("household-copy.gnucash");

        withOneMoreAccount(book).save(copy);

        assertThat(AccStore.load(copy).accounts()).extracting(Account::name).contains("Savings");
    }

    /** A copy of the {@code common.gnucash} fixture, alone in a new folder, so a lock file can be put beside it. */
    private Path bookInItsOwnFolder() throws IOException {
        Path folder = Files.createTempDirectory("druvu-acc-save-lock");
        folders.add(folder);
        Path book = folder.resolve("household.gnucash");
        try (InputStream fixture = SaveLockTest.class.getResourceAsStream("/common.gnucash")) {
            assertThat(fixture).as("the common.gnucash fixture").isNotNull();
            Files.copy(fixture, book);
        }
        return book;
    }

    /** Where GnuCash puts its lock for this book. */
    private static Path lockOf(Path book) {
        return book.resolveSibling(book.getFileName() + ".LCK");
    }

    /** The book, loaded for writing, with an account that is not in the file yet. */
    private static WritableAccStore withOneMoreAccount(Path book) {
        WritableAccStore store = AccStore.loadWritable(book);
        String actifId = store.accountByName("Root Account:Actif").orElseThrow().id();
        store.addAccount(Account.of(store.newId(), "Savings", AccountType.BANK)
                .withCommodity(CommodityId.CHF)
                .withParent(actifId));
        return store;
    }
}
