package tachiyomi.core.common.util.lang

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import rx.Observable
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Awaits the single item of an RxJava 1 [Observable] (what legacy Aniyomi extensions return). */
suspend fun <T> Observable<T>.awaitSingle(): T = suspendCancellableCoroutine { cont ->
    val subscription = single().subscribe(
        { value -> if (cont.isActive) cont.resume(value) },
        { error -> if (cont.isActive) cont.resumeWithException(error) }
    )
    cont.invokeOnCancellation { subscription.unsubscribe() }
}

suspend fun <T> withIOContext(block: suspend kotlinx.coroutines.CoroutineScope.() -> T): T = withContext(Dispatchers.IO, block)
