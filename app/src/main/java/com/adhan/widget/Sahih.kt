package com.adhan.widget

import android.content.Context

/**
 * The whole of Sahih al-Bukhari and Sahih Muslim (one .tsv per book in assets/sahih, from the public-domain
 * fawazahmed0/hadith-api editions): each hadith as the book has it, with its number and kitab.
 * A book is read on first use (a second or so), off the main thread, and kept.
 */
object Sahih {
    enum class Collection(val file: String) { BUKHARI("bukhari"), MUSLIM("muslim") }

    /** [seq] is unique in its book (the source's own, sometimes «402.2»); [number] the usual number («» for Muslim's introduction). */
    class Item(val seq: String, val number: String, val kitab: Int, val text: String) {
        @Volatile var folded: String? = null
    }

    class Book(val kitabs: List<String>, val items: List<Item>)

    private val books = HashMap<Collection, Book>()

    fun loaded(c: Collection): Book? = synchronized(books) { books[c] }

    /** Blocking: call it off the main thread. */
    fun load(ctx: Context, c: Collection): Book = synchronized(c) {
        // Once per book, however many ask while it is being read.
        loaded(c)?.let { return it }
        var kitabs = emptyList<String>()
        val items = ArrayList<Item>(7600)
        ctx.assets.open("sahih/${c.file}.tsv").bufferedReader().useLines { lines ->
            lines.forEach { line ->
                if (line.startsWith("#")) {
                    kitabs = line.substring(1).split('|')
                    return@forEach
                }
                val p = line.split('\t', limit = 4)
                if (p.size == 4) items += Item(p[0], p[1], p[2].toInt(), p[3])
            }
        }
        return Book(kitabs, items).also { synchronized(books) { books[c] = it } }
    }

    fun name(c: Collection) = if (c == Collection.BUKHARI) t("صحيح البخاري") else t("صحيح مسلم")

    /** «صحيح البخاري (٨) · كتاب الإيمان» */
    fun reference(c: Collection, book: Book, item: Item): String {
        val kitab = t("كتاب {0}", t(book.kitabs[item.kitab]))
        // The number in brackets beside the book's name: next to the kitab, right-to-left could move it.
        return if (item.number.isEmpty()) "${name(c)} · $kitab" else t("{0} ({1}) · {2}", name(c), item.number, kitab)
    }

    fun key(c: Collection, item: Item) = "s:${c.file}:${item.seq}"
}
