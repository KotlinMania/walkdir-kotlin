// port-lint: source error.rs
package io.github.kotlinmania.walkdir.error

import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.core.fmt.fmt
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.walkdir.dent.DirEntry

/**
 * An error produced by recursively walking a directory.
 *
 * This error type is a light wrapper around [std.io.Error]. In
 * particular, it adds the following information:
 *
 * * The depth at which the error occurred in the file tree, relative to the
 * root.
 * * The path, if any, associated with the IO error.
 * * An indication that a loop occurred when following symbolic links. In this
 * case, there is no underlying IO error.
 *
 * To maintain good ergonomics, this type has a
 * [`impl.From.Error.forLoop.std.io.Error`][impl] defined which preserves the original context.
 * This allows you to use an [io.Result] with methods in this crate if you don't care about
 * accessing the underlying error data in a structured form.
 *
 * [std.io.Error]: https://doc.rust-lang.org/stable/std/io/struct.Error.html
 * [io.Result]: https://doc.rust-lang.org/stable/std/io/type.Result.html
 * [impl]: struct.Error.html#impl-From%3CError%3E
 */
public open class Error(
    internal var depth: Int,
    public var inner: ErrorInner,
) : io.github.kotlinmania.rustlang.core.error.Error {
    /**
     * Returns the path associated with this error if one exists.
     *
     * For example, if an error occurred while opening a directory handle,
     * the error will include the path passed to [std.fs.readDir].
     *
     * [std.fs.readDir]: https://doc.rust-lang.org/stable/std/fs/fn.readDir.html
     */
    public open fun path(): Path? =
        run {
            val matchVal = this.inner
            when {
                matchVal is ErrorInner.Io && matchVal.path == null -> null
                matchVal is ErrorInner.Io && matchVal.path != null -> {
                    val path = matchVal.path!!
                    path
                }
                matchVal is ErrorInner.Loop -> {
                    val child = matchVal.child
                    child
                }
                else -> error("unreachable")
            }
        }

    /**
     * Returns the path at which a cycle was detected.
     *
     * If no cycle was detected, [None] is returned.
     *
     * A cycle is detected when a directory entry is equivalent to one of
     * its ancestors.
     *
     * To get the path to the child directory entry in the cycle, use the
     * [path] method.
     *
     * [None]: https://doc.rust-lang.org/stable/std/option/enum.Option.html#variant.None
     * [path]: struct.Error.html#path
     */
    public open fun loopAncestor(): Path? =
        when (val matchVal = this.inner) {
            is ErrorInner.Loop -> {
                val ancestor = matchVal.ancestor
                ancestor
            }
            else -> null
        }

    /**
     * Returns the depth at which this error occurred relative to the root.
     *
     * The smallest depth is `0` and always corresponds to the path given to
     * the [new] function on [WalkDir]. Its direct descendents have depth
     * `1`, and their descendents have depth `2`, and so on.
     *
     * [new]: struct.WalkDir.html#method.new
     * [WalkDir]: struct.WalkDir.html
     */
    public open fun depth(): Int = this.depth

    /**
     * Inspect the original [io.Error] if there is one.
     *
     * [None] is returned if the [Error] doesn't correspond to an
     * [io.Error]. This might happen, for example, when the error was
     * produced because a cycle was found in the directory tree while
     * following symbolic links.
     *
     * This method returns a borrowed value that is bound to the scope of the [Error]. To
     * obtain an owned value, the [intoIoError] can be used instead.
     *
     * > This is the original [io.Error] and is _not_ the same as
     * > [`impl.From.Error.forLoop.std.io.Error`][impl] which contains additional context about the
     * error.
     *
     * # Example
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
     * import io.github.kotlinmania.rustlang.core.result.Result
     * import io.github.kotlinmania.rustlang.std.path.Path
     * import walkdir.WalkDir
     *
     * for (entry in WalkDir.new("foo")) {
     *     when (entry) { is Result.Ok -> {
     *         val entry1 = entry.okValue()
     *         println("${entry1.path().display()}")
     *     }; is Result.Err -> {
     *         val err = entry.errValue()
     *         val path = err.path().unwrapOr(Path.new("")).display()
     *         println("failed to access entry $path")
     *         when (val matchVal = err.ioError()) {
     *             null -> {}
     *             else -> {
     *                 val inner = matchVal
     *                 when (inner.kind()) {
     *                     ErrorKind.InvalidData -> {
     *                         println("entry contains invalid data: $inner")
     *                     }
     *                     ErrorKind.PermissionDenied -> {
     *                         println("Missing permission to read entry: $inner")
     *                     }
     *                     else -> {
     *                         println("Unexpected error occurred: $inner")
     *                     }
     *                 }
     *             }
     *         }
     *     } }
     * }
     * ```
     *
     * [None]: https://doc.rust-lang.org/stable/std/option/enum.Option.html#variant.None
     * [io.Error]: https://doc.rust-lang.org/stable/std/io/struct.Error.html
     * [From]: https://doc.rust-lang.org/stable/std/convert/trait.From.html
     * [Error]: struct.Error.html
     * [intoIoError]: struct.Error.html#method.intoIoError
     * [impl]: struct.Error.html#impl-From%3CError%3E
     */
    public open fun ioError(): io.github.kotlinmania.rustlang.core.io.error.Error? =
        when (val matchVal = this.inner) {
            is ErrorInner.Io -> {
                val err = matchVal.err
                err
            }
            is ErrorInner.Loop -> null
        }

    /**
     * Similar to [ioError] except consumes self to convert to the original
     * [io.Error] if one exists.
     *
     * [ioError]: struct.Error.html#method.ioError
     * [io.Error]: https://doc.rust-lang.org/stable/std/io/struct.Error.html
     */
    public open fun intoIoError(): io.github.kotlinmania.rustlang.core.io.error.Error? =
        when (val matchVal = this.inner) {
            is ErrorInner.Io -> {
                val err = matchVal.err
                err
            }
            is ErrorInner.Loop -> null
        }

    public open fun description(): String =
        when (val matchVal = this.inner) {
            is ErrorInner.Io -> {
                val err = matchVal.err
                err.description()
            }
            is ErrorInner.Loop -> "file system loop found"
        }

    public open fun cause(): io.github.kotlinmania.rustlang.core.error.Error? = this.source()

    public open fun source(): io.github.kotlinmania.rustlang.core.error.Error? =
        when (val matchVal = this.inner) {
            is ErrorInner.Io -> {
                val err = matchVal.err
                err
            }
            is ErrorInner.Loop -> null
        }

    public open fun fmt(f: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> =
        run {
            val matchVal = this.inner
            when {
                matchVal is ErrorInner.Io && matchVal.path == null -> {
                    val err = matchVal.err
                    err.fmt(f)
                }
                matchVal is ErrorInner.Io && matchVal.path != null -> {
                    val path = matchVal.path!!
                    val err1 = matchVal.err
                    run { f.append("IO error for operation on ${path.display()}: $err1"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
                }
                matchVal is ErrorInner.Loop -> {
                    val ancestor = matchVal.ancestor
                    val child = matchVal.child
                    run { f.append("File system loop found: ${child.display()} points to an ancestor ${ancestor.display()}"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
                }
                else -> error("unreachable")
            }
        }

    public companion object {
        public fun fromPath(depth: Int, pb: PathBuf, err: io.github.kotlinmania.rustlang.core.io.error.Error): Error = Error(depth = depth, inner = ErrorInner.Io(path = pb, err = err))

        public fun fromEntry(dent: DirEntry, err: io.github.kotlinmania.rustlang.core.io.error.Error): Error = Error(depth = dent.depth(), inner = ErrorInner.Io(path = dent.path().toPathBuf(), err = err))

        public fun fromIo(depth: Int, err: io.github.kotlinmania.rustlang.core.io.error.Error): Error = Error(depth = depth, inner = ErrorInner.Io(path = null, err = err))

        public fun fromLoop(depth: Int, ancestor: Path, child: Path): Error = Error(depth = depth, inner = ErrorInner.Loop(ancestor = ancestor.toPathBuf(), child = child.toPathBuf()))
    }
}

public sealed class ErrorInner {
    public data class Io(public var path: PathBuf?, public var err: io.github.kotlinmania.rustlang.core.io.error.Error) : ErrorInner()
    public data class Loop(public var ancestor: PathBuf, public var child: PathBuf) : ErrorInner()
}

/**
 * Convert the [Error] to an [io.Error], preserving the original
 * [Error] as the ["inner error"]. Note that this also makes the display
 * of the error include the context.
 *
 * This is different from [intoIoError] which returns the original
 * [io.Error].
 *
 * [Error]: struct.Error.html
 * [io.Error]: https://doc.rust-lang.org/stable/std/io/struct.Error.html
 * ["inner error"]: https://doc.rust-lang.org/std/io/struct.Error.html#method.intoInner
 * [intoIoError]: struct.WalkDir.html#method.intoIoError
 */
public fun fromError(walkErr: Error): io.github.kotlinmania.rustlang.core.io.error.Error {
    val kind =
        when {
            walkErr.inner is ErrorInner.Io -> {
                val err = (walkErr.inner as ErrorInner.Io).err
                err.kind()
            }
            else -> {
                ErrorKind.Other
            }
        }
    return io.github.kotlinmania.rustlang.core.io.error.Error.new(kind, walkErr)
}
