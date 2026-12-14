package com.infooo.liveupdater.core

/** What an observation that is not a fresh reading means for a tracked session. */
enum class Missing { KEEP, HOLD_NOW, HOLD_AFTER_GRACE, END }

fun missingEvidence(tracked: Boolean, sourcePresentsItself: Boolean, ongoing: Boolean): Missing = when {
    !tracked -> Missing.KEEP
    sourcePresentsItself -> Missing.HOLD_NOW
    // The source dropped its ongoing state: the operation is over, with an unknown result.
    !ongoing -> Missing.END
    else -> Missing.HOLD_AFTER_GRACE
}
