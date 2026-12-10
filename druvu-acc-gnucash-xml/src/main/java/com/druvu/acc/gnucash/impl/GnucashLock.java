package com.druvu.acc.gnucash.impl;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import lombok.experimental.UtilityClass;

/**
 * The lock GnuCash keeps on a book it has open: a file beside the book, named like the book plus {@code .LCK}.
 *
 * <p>GnuCash never reads the book again while it is open and writes the whole file at its next save. Anything written
 * into the file in between is lost at that save, without a word.
 *
 * @author Deniss Larka <br>
 *     on 10 Dec 2026
 */
@UtilityClass
final class GnucashLock {

    private static final String LOCK_SUFFIX = ".LCK";

    /**
     * Refuses to go on when GnuCash has the book open.
     *
     * @param book the book about to be written
     * @throws IOException if GnuCash's lock file is beside the book; the message says what to do
     */
    static void refuseIfOpenInGnucash(Path book) throws IOException {
        final Path lock = book.resolveSibling(book.getFileName() + LOCK_SUFFIX);
        if (Files.exists(lock)) {
            throw new IOException("Refusing to write " + book + ": GnuCash has this book open (its lock file "
                    + lock.getFileName() + " is beside it), and its next save would overwrite what is written now."
                    + " Close the book in GnuCash and run again. If GnuCash is not running, the lock is left over"
                    + " from a crash: delete " + lock.getFileName() + " and run again.");
        }
    }
}
