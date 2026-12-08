package io.github.kotlinmania.walkdir

import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.std.fs.ReadDir
import io.github.kotlinmania.walkdir.dent.DirEntry
import io.github.kotlinmania.walkdir.error.Error
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A result type for walkdir operations.
 *
 * Note that this result type embeds the error type in this crate. This
 * is only useful if you care about the additional information provided by
 * the error (such as the path associated with the error or whether a loop
 * was dectected). If you want things to Just Work, then you can use
 * [io.Result] instead since the error type in this package will
 * automatically convert to an [io.Result] when using the [tryBlock] macro.
 *
 * [io.Result]: https://doc.rust-lang.org/stable/std/io/type.Result.html
 * [tryBlock]: https://doc.rust-lang.org/stable/std/macro.try.html
 */
public typealias Result<T> = io.github.kotlinmania.rustlang.core.result.Result<T, Error>

/**
 * A sequence of unconsumed directory entries.
 *
 * This represents the opened or closed state of a directory handle. When
 * open, future entries are read by iterating over the raw `fs.ReadDir`.
 * When closed, all future entries are read into memory. Iteration then
 * proceeds over a [Vec.fs.DirEntry].
 *
 * [fs.ReadDir]: https://doc.rust-lang.org/stable/std/fs/struct.ReadDir.html
 * [Vec.fs.DirEntry]: https://doc.rust-lang.org/stable/std/vec/struct.Vec.html
 */
public sealed class DirList {
    /**
     * An opened handle.
     *
     * This includes the depth of the handle itself.
     *
     * If there was an error with the initial [fs.readDir] call, then it
     * is stored here. (We use an [Option] to make yielding the error
     * exactly once simpler.)
     *
     * [fs.readDir]: https://doc.rust-lang.org/stable/std/fs/fn.readDir.html
     * [Option]: https://doc.rust-lang.org/stable/std/option/enum.Option.html
     */
    public class Opened internal constructor(public var depth: Int, itCtorArg: io.github.kotlinmania.rustlang.core.result.Result<ReadDir, Error?>) : DirList() {
        public var it: io.github.kotlinmania.rustlang.core.result.Result<ReadDir, Error?> = itCtorArg
            internal set

        public operator fun component1(): Int = this.depth

        public operator fun component2(): io.github.kotlinmania.rustlang.core.result.Result<ReadDir, Error?> = this.it

        public fun copy(depth: Int = this.depth, it: io.github.kotlinmania.rustlang.core.result.Result<ReadDir, Error?> = this.it): Opened = Opened(depth = depth, itCtorArg = it)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Opened) return false
            if (this.depth != other.depth) return false
            if (this.it != other.it) return false
            return true
        }

        override fun hashCode(): Int {
            var result = this.depth.hashCode()
            result = 31 * result + this.it.hashCode()
            return result
        }

        public companion object {
            public operator fun invoke(
                depth: Int,
                it: io.github.kotlinmania.rustlang.core.result.Result<ReadDir, Error?>,
            ): Opened = Opened(
                depth = depth,
                itCtorArg = it,
            )
        }
    }
    /**
     * A closed handle.
     *
     * All remaining directory entries are read into memory.
     */
    public class Closed internal constructor(valueCtorArg: ArrayDeque<Result<DirEntry>>) : DirList() {
        public var value: ArrayDeque<Result<DirEntry>> = valueCtorArg
            internal set

        public operator fun component1(): ArrayDeque<Result<DirEntry>> = this.value

        public fun copy(value: ArrayDeque<Result<DirEntry>> = this.value): Closed = Closed(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Closed) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: ArrayDeque<Result<DirEntry>>,
            ): Closed = Closed(
                valueCtorArg = value,
            )
        }
    }

    public open fun close() {
        var selfMut = this
        if (selfMut is DirList.Opened) {
            selfMut = DirList.Closed(Vec.from(selfMut.toList()).intoIter())
        }
    }

    public open fun next(): Result<DirEntry>? =
        when (this) {
            is DirList.Closed -> {
                val (it) = this
                it.next()
            }
            is DirList.Opened -> {
                val depth = this.depth
                var it1 = this.it
                when (it1) { is RustResult.Ok -> {
                    var rd = it1.okValue()
                    rd.next()?.let({ r -> when (r) { is RustResult.Ok -> {
                        val r1 = r.okValue()
                        DirEntry.fromEntry(depth + 1, r1)
                    }; is RustResult.Err -> {
                        val err = r.errValue()
                        RustResult.Err(Error.fromIo(depth + 1, err))
                    } } })
                }; is RustResult.Err -> {
                    var err = it1.errValue()
                    err.take()?.let({ RustResult.Err(it) })
                } }
            }
        }
}
