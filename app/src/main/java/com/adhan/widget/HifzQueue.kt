package com.adhan.widget

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

/**
 * The player's queue for a memorisation repeat ([Hifz.Plan]): never the whole repeat (up to
 * 286,001 items) but a batch at a time. Each item carries the plan and its place in it (in its
 * request metadata, which reaches the playback service), so the service adds the next batch as
 * the queue runs low ([topUpFrom]) and drops what was heard long ago ([trimBefore]) — the whole
 * repeat plays, in the background too, with a queue of a few hundred items.
 */
object HifzQueue {
    private const val PLAN = "hifz_plan"
    private const val INDEX = "hifz_index"

    /** Items given at a time; a new batch when fewer than [LOW] are left; [BEHIND] kept behind for «previous». */
    const val BATCH = 300
    const val LOW = 100
    const val BEHIND = 200

    /** Item [from] … of [plan] in [reciter]'s voice, at most [count]: each ayah's item made once (its file checked). */
    fun items(ctx: Context, plan: Hifz.Plan, reciter: QuranAudio.Reciter, from: Int, count: Int = BATCH): List<MediaItem> {
        val made = HashMap<Int, MediaItem>()
        val code = plan.encode()
        return (from until minOf(plan.size, from + count)).map { i ->
            val ayah = plan.ayahAt(i)
            val base = made.getOrPut(ayah) {
                QuranAudio.item(ctx, if (ayah < 0) QuranAudio.basmalaId(reciter, plan.basmalaSura) else QuranAudio.ayahId(reciter, ayah))
            }
            tagged(base, code, i)
        }
    }

    /** [item] marked as item [index] of the plan [code]. */
    fun tagged(item: MediaItem, code: String, index: Int): MediaItem = item.buildUpon()
        .setRequestMetadata(
            MediaItem.RequestMetadata.Builder()
                .setExtras(Bundle().apply { putString(PLAN, code); putInt(INDEX, index) })
                .build(),
        )
        .build()

    /** The plan [item] belongs to, as written ([Hifz.Plan.encode]), or null. */
    fun planOf(item: MediaItem?): String? = item?.requestMetadata?.extras?.getString(PLAN)

    /** [item]'s place in its plan, or -1. */
    fun indexOf(item: MediaItem?): Int = item?.requestMetadata?.extras?.getInt(INDEX, -1) ?: -1

    /**
     * Where the next batch of [p]'s repeat starts, when one is due now: the item playing and the
     * last queued are of the same plan (nothing else was queued after it), fewer than [LOW] are
     * left, and the plan isn't all queued. Null otherwise.
     */
    fun topUpFrom(p: Player): Int? {
        if (p.mediaItemCount == 0) return null
        val plan = planOf(p.currentMediaItem) ?: return null
        val tail = p.getMediaItemAt(p.mediaItemCount - 1)
        if (planOf(tail) != plan) return null
        val next = indexOf(tail) + 1
        return next.takeIf {
            it > 0 && it < (Hifz.Plan.decode(plan)?.size ?: 0) && p.mediaItemCount - 1 - p.currentMediaItemIndex < LOW
        }
    }

    /** How many items of a repeat to drop from the queue's start (heard long ago), keeping [BEHIND] for «previous». */
    fun trimBefore(p: Player): Int {
        val cur = p.currentMediaItemIndex
        if (cur <= BEHIND + BATCH || planOf(p.currentMediaItem) == null) return 0
        if (planOf(p.getMediaItemAt(0)) != planOf(p.currentMediaItem)) return 0
        return cur - BEHIND
    }
}
