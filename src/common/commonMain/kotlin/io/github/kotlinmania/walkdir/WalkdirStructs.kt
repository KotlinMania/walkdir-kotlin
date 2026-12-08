package io.github.kotlinmania.walkdir

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.cmp.Ordering
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Equal
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Greater
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Less
import io.github.kotlinmania.rustlang.core.cmp.cmp
import io.github.kotlinmania.rustlang.core.cmp.min
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.mem.kmCompareValues
import io.github.kotlinmania.rustlang.core.num.checkedAdd
import io.github.kotlinmania.rustlang.core.num.checkedSub
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.std.fs.metadata
import io.github.kotlinmania.rustlang.std.fs.readDir
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.samefile.Handle
import io.github.kotlinmania.walkdir.dent.DirEntry
import io.github.kotlinmania.walkdir.error.Error
import io.github.kotlinmania.walkdir.util.deviceNum
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A builder to create an iterator for recursively walking a directory.
 *
 * Results are returned in depth first fashion, with directories yielded
 * before their contents. If [contentsFirst] is true, contents are yielded
 * before their directories. The order is unspecified but if [sortBy] is
 * given, directory entries are sorted according to this function. Directory
 * entries `.` and `..` are always omitted.
 *
 * If an error occurs at any point during iteration, then it is returned in
 * place of its corresponding directory entry and iteration continues as
 * normal. If an error occurs while opening a directory for reading, then it
 * is not descended into (but the error is still yielded by the iterator).
 * Iteration may be stopped at any time. When the iterator is destroyed, all
 * resources associated with it are freed.
 *
 * [contentsFirst]: struct.WalkDir.html#method.contentsFirst
 * [sortBy]: struct.WalkDir.html#method.sortBy
 *
 * # Usage
 *
 * This type implements [IntoIterator] so that it may be used as the subject
 * of a `for` loop. You may need to call [intoIter] explicitly if you want
 * to use iterator adapters such as [filterEntry].
 *
 * Idiomatic use of this type should use method chaining to set desired
 * options. For example, this only shows entries with a depth of `1`, `2` or
 * `3` (relative to `foo`):
 *
 * ```kotlin
 * import error.Error
 * import io.github.kotlinmania.rustlang.core.result.Result as RustResult
 *
 * for (entry in WalkDir.new("foo").minDepth(1).maxDepth(3).intoIter()) {
 *     println("${when (val tryResult = entry) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Unit, Error>(tryResult.errValue()) }.path().display()}")
 * }
 * return RustResult.Ok<Unit, Error>(Unit)
 * ```
 *
 * [IntoIterator]: https://doc.rust-lang.org/stable/std/iter/trait.IntoIterator.html
 * [intoIter]: https://doc.rust-lang.org/nightly/core/iter/trait.IntoIterator.html#tymethod.intoIter
 * [filterEntry]: struct.IntoIter.html#method.filterEntry
 *
 * Note that the iterator by default includes the top-most directory. Since
 * this is the only directory yielded with depth `0`, it is easy to ignore it
 * with the [minDepth] setting:
 *
 * ```kotlin
 * import error.Error
 * import io.github.kotlinmania.rustlang.core.result.Result as RustResult
 *
 * for (entry in WalkDir.new("foo").minDepth(1).intoIter()) {
 *     println("${when (val tryResult = entry) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Unit, Error>(tryResult.errValue()) }.path().display()}")
 * }
 * return RustResult.Ok<Unit, Error>(Unit)
 * ```
 *
 * [minDepth]: struct.WalkDir.html#method.minDepth
 *
 * This will only return descendents of the `foo` directory and not `foo`
 * itself.
 *
 * # Loops
 *
 * This iterator (like most/all recursive directory iterators) assumes that
 * no loops can be made with *hard* links on your file system. In particular,
 * this would require creating a hard link to a directory such that it creates
 * a loop. On most platforms, this operation is illegal.
 *
 * Note that when following symbolic/soft links, loops are detected and an
 * error is reported.
 */
public open class WalkDir(
    public var opts: WalkDirOptions,
    public var root: PathBuf,
) : Iterable<Result<DirEntry>> {
    override fun iterator(): Iterator<Result<DirEntry>> = this.intoIter().iterator()

    /**
     * Set the minimum depth of entries yielded by the iterator.
     *
     * The smallest depth is `0` and always corresponds to the path given
     * to the `new` function on this type. Its direct descendents have depth
     * `1`, and their descendents have depth `2`, and so on.
     */
    public open fun minDepth(depth: Int): WalkDir {
        this.opts.minDepth = depth
        if (this.opts.minDepth > this.opts.maxDepth) {
            this.opts.minDepth = this.opts.maxDepth
        }
        return this
    }

    /**
     * Set the maximum depth of entries yield by the iterator.
     *
     * The smallest depth is `0` and always corresponds to the path given
     * to the `new` function on this type. Its direct descendents have depth
     * `1`, and their descendents have depth `2`, and so on.
     *
     * Note that this will not simply filter the entries of the iterator, but
     * it will actually avoid descending into directories when the depth is
     * exceeded.
     */
    public open fun maxDepth(depth: Int): WalkDir {
        this.opts.maxDepth = depth
        if (this.opts.maxDepth < this.opts.minDepth) {
            this.opts.maxDepth = this.opts.minDepth
        }
        return this
    }

    /**
     * Follow symbolic links. By default, this is disabled.
     *
     * When `yes` is `true`, symbolic links are followed as if they were
     * normal directories and files. If a symbolic link is broken or is
     * involved in a loop, an error is yielded.
     *
     * When enabled, the yielded [DirEntry] values represent the target of
     * the link while the path corresponds to the link. See the [DirEntry]
     * type for more details.
     *
     * [DirEntry]: struct.DirEntry.html
     */
    public open fun followLinks(yes: Boolean): WalkDir {
        this.opts.followLinks = yes
        return this
    }

    /**
     * Follow symbolic links if these are the root of the traversal.
     * By default, this is enabled.
     *
     * When `yes` is `true`, symbolic links on root paths are followed
     * which is effective if the symbolic link points to a directory.
     * If a symbolic link is broken or is involved in a loop, an error is yielded
     * as the first entry of the traversal.
     *
     * When enabled, the yielded [DirEntry] values represent the target of
     * the link while the path corresponds to the link. See the [DirEntry]
     * type for more details, and all future entries will be contained within
     * the resolved directory behind the symbolic link of the root path.
     *
     * [DirEntry]: struct.DirEntry.html
     */
    public open fun followRootLinks(yes: Boolean): WalkDir {
        this.opts.followRootLinks = yes
        return this
    }

    /**
     * Set the maximum number of simultaneously open file descriptors used
     * by the iterator.
     *
     * `n` must be greater than or equal to `1`. If `n` is `0`, then it is set
     * to `1` automatically. If this is not set, then it defaults to some
     * reasonably low number.
     *
     * This setting has no impact on the results yielded by the iterator
     * (even when `n` is `1`). Instead, this setting represents a trade off
     * between scarce resources (file descriptors) and memory. Namely, when
     * the maximum number of file descriptors is reached and a new directory
     * needs to be opened to continue iteration, then a previous directory
     * handle is closed and has its unyielded entries stored in memory. In
     * practice, this is a satisfying trade off because it scales with respect
     * to the *depth* of your file tree. Therefore, low values (even `1`) are
     * acceptable.
     *
     * Note that this value does not impact the number of system calls made by
     * an exhausted iterator.
     *
     * # Platform behavior
     *
     * On Windows, if `followLinks` is enabled, then this limit is not
     * respected. In particular, the maximum number of file descriptors opened
     * is proportional to the depth of the directory tree traversed.
     */
    public open fun maxOpen(n: Int): WalkDir {
        var n1 = n
        if (n1 == 0) {
            n1 = 1
        }
        this.opts.maxOpen = n1
        return this
    }

    /**
     * Set a function for sorting directory entries with a comparator
     * function.
     *
     * If a compare function is set, the resulting iterator will return all
     * paths in sorted order. The compare function will be called to compare
     * entries from the same directory.
     *
     * ```kotlin
     * WalkDir.new("foo").sortBy({ a, b -> a.fileName().cmp(b.fileName()) })
     * ```
     */
    public open fun sortBy(cmp: (DirEntry, DirEntry) -> Ordering): WalkDir {
        this.opts.sorter = cmp
        return this
    }

    /**
     * Set a function for sorting directory entries with a key extraction
     * function.
     *
     * If a compare function is set, the resulting iterator will return all
     * paths in sorted order. The compare function will be called to compare
     * entries from the same directory.
     *
     * ```kotlin
     * WalkDir.new("foo").sortByKey({ a -> a.fileName().toOwned() })
     * ```
     */
    public open fun <K> sortByKey(cmp: (DirEntry) -> K): WalkDir = this.sortBy({ a, b -> kmCompareValues(cmp(a), cmp(b)).let { cmpSign -> when { cmpSign < 0 -> Ordering.Less; cmpSign > 0 -> Ordering.Greater; else -> Ordering.Equal } } })

    /**
     * Sort directory entries by file name, to ensure a deterministic order.
     *
     * This is a convenience function for calling `Self.sortBy()`.
     *
     * ```kotlin
     * WalkDir.new("foo").sortByFileName()
     * ```
     */
    public open fun sortByFileName(): WalkDir = this.sortBy({ a, b -> a.fileName().cmp(b.fileName()) })

    /**
     * Yield a directory's contents before the directory itself. By default,
     * this is disabled.
     *
     * When `yes` is `false` (as is the default), the directory is yielded
     * before its contents are read. This is useful when, e.g. you want to
     * skip processing of some directories.
     *
     * When `yes` is `true`, the iterator yields the contents of a directory
     * before yielding the directory itself. This is useful when, e.g. you
     * want to recursively delete a directory.
     *
     * # Example
     *
     * Assume the following directory tree:
     *
     * ```text
     * foo/
     *   abc/
     *     qrs
     *     tuv
     *   def/
     * ```
     *
     * With contentsFirst disabled (the default), the following code visits
     * the directory tree in depth-first order:
     *
     * ```kotlin
     * for (entry in WalkDir.new("foo").intoIter()) {
     *     val entry1 = entry.unwrap()
     *     println("${entry1.path().display()}")
     * }
     * // foo
     * // foo/abc
     * // foo/abc/qrs
     * // foo/abc/tuv
     * // foo/def
     * ```
     *
     * With contentsFirst enabled:
     *
     * ```kotlin
     * for (entry in WalkDir.new("foo").contentsFirst(true).intoIter()) {
     *     val entry1 = entry.unwrap()
     *     println("${entry1.path().display()}")
     * }
     * // foo/abc/qrs
     * // foo/abc/tuv
     * // foo/abc
     * // foo/def
     * // foo
     * ```
     */
    public open fun contentsFirst(yes: Boolean): WalkDir {
        this.opts.contentsFirst = yes
        return this
    }

    /**
     * Do not cross file system boundaries.
     *
     * When this option is enabled, directory traversal will not descend into
     * directories that are on a different file system from the root path.
     *
     * Currently, this option is only supported on Unix and Windows. If this
     * option is used on an unsupported platform, then directory traversal
     * will immediately return an error and will not yield any entries.
     */
    public open fun sameFileSystem(yes: Boolean): WalkDir {
        this.opts.sameFileSystem = yes
        return this
    }

    public open fun intoIter(): IntoIter = IntoIter(opts = this.opts, start = this.root, stackList = Vec.new<DirList>(), stackPath = Vec.new<Ancestor>(), oldestOpened = 0, depth = 0, deferredDirs = Vec.new<DirEntry>(), rootDevice = null)

    public companion object {
        /**
         * Create a builder for a recursive directory iterator starting at the
         * file path `root`. If `root` is a directory, then it is the first item
         * yielded by the iterator. If `root` is a file, then it is the first
         * and only item yielded by the iterator. If `root` is a symlink, then it
         * is always followed for the purposes of directory traversal. (A root
         * `DirEntry` still obeys its documentation with respect to symlinks and
         * the `followLinks` setting.)
         */
        public fun new(root: Path): WalkDir = WalkDir(opts = WalkDirOptions(followLinks = false, followRootLinks = true, maxOpen = 10, minDepth = 0, maxDepth = Int.MAX_VALUE, sorter = null, contentsFirst = false, sameFileSystem = false), root = root.toPathBuf())
    }
}

public open class WalkDirOptions(
    public var followLinks: Boolean,
    public var followRootLinks: Boolean,
    public var maxOpen: Int,
    public var minDepth: Int,
    public var maxDepth: Int,
    public var sorter: (DirEntry, DirEntry) -> Ordering?,
    public var contentsFirst: Boolean,
    public var sameFileSystem: Boolean,
) {
    public open fun fmt(f: StringBuilder): io.github.kotlinmania.rustlang.core.result.Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> {
        val sorterStr =
            if (this.sorter != null) {
                // FnMut isn't `Debug`
                "Some(...)"
            } else {
                "None"
            }
        return run { DebugStruct(f, "WalkDirOptions").field("follow_links", this.followLinks).field("follow_root_link", this.followRootLinks).field("max_open", this.maxOpen).field("min_depth", this.minDepth).field("max_depth", this.maxDepth).field("sorter", sorterStr).field("contents_first", this.contentsFirst).field("same_file_system", this.sameFileSystem).finish(); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
    }

    public companion object
}

/**
 * An iterator for recursively descending into a directory.
 *
 * A value with this type must be constructed with the [WalkDir] type, which
 * uses a builder pattern to set options such as min/max depth, max open file
 * descriptors and whether the iterator should follow symbolic links. After
 * constructing a `WalkDir`, call [intoIter] at the end of the chain.
 *
 * The order of elements yielded by this iterator is unspecified.
 *
 * [WalkDir]: struct.WalkDir.html
 * [intoIter]: struct.WalkDir.html#intoIter.v
 */
public open class IntoIter internal constructor(
    /**
     * Options specified in the builder. Depths, max fds, etc.
     */
    public var opts: WalkDirOptions,
    /**
     * The start path.
     *
     * This is only `Some(...)` at the beginning. After the first iteration,
     * this is always `None`.
     */
    public var start: PathBuf?,
    stackListCtorArg: Vec<DirList, Global>,
    stackPathCtorArg: Vec<Ancestor, Global>,
    /**
     * An index into `stackList` that points to the oldest open directory
     * handle. If the maximum fd limit is reached and a new directory needs to
     * be read, the handle at this index is closed before the new directory is
     * opened.
     */
    public var oldestOpened: Int,
    /**
     * The current depth of iteration (the length of the stack at the
     * beginning of each iteration).
     */
    public var depth: Int,
    deferredDirsCtorArg: Vec<DirEntry, Global>,
    /**
     * The device of the root file path when the first call to `next` was
     * made.
     *
     * If the `sameFileSystem` option isn't enabled, then this is always
     * `None`. Conversely, if it is enabled, this is always `Some(...)` after
     * handling the root path.
     */
    public var rootDevice: ULong?,
) : Iterable<Result<DirEntry>> {
    /**
     * A stack of open (up to max fd) or closed handles to directories.
     * An open handle is a plain [fs.ReadDir] while a closed handle is
     * a `Vec<fs.DirEntry>` corresponding to the as-of-yet consumed entries.
     *
     * [fs.ReadDir]: https://doc.rust-lang.org/stable/std/fs/struct.ReadDir.html
     */
    public var stackList: Vec<DirList, Global> = stackListCtorArg
        internal set

    /**
     * A stack of file paths.
     *
     * This is *only* used when [followLinks] is enabled. In all other
     * cases this stack is empty.
     *
     * [followLinks]: struct.WalkDir.html#method.followLinks
     */
    public var stackPath: Vec<Ancestor, Global> = stackPathCtorArg
        internal set

    /**
     * A list of DirEntries corresponding to directories, that are
     * yielded after their contents has been fully yielded. This is only
     * used when `contentsFirst` is enabled.
     */
    public var deferredDirs: Vec<DirEntry, Global> = deferredDirsCtorArg
        internal set

    override fun iterator(): Iterator<Result<DirEntry>> = object : AbstractIterator<Result<DirEntry>>() {
        override fun computeNext() {
            when (val v = this@IntoIter.next()) {
                null -> done()
                else -> setNext(v)
            }
        }
    }

    /**
     * Advances the iterator and returns the next value.
     *
     * # Errors
     *
     * If the iterator fails to retrieve the next value, this method returns
     * an error value. The error will be wrapped in an Option.Some.
     */
    public open fun next(): Result<DirEntry>? {
        when (val matchVal = this.start.also { this.start = null }) {
            null -> {}
            else -> {
                val start = matchVal
                if (this.opts.sameFileSystem) {
                    val result = deviceNum(start).mapErr({ e -> Error.fromPath(0, start.clone(), e) })
                    this.rootDevice = when (result) { is RustResult.Ok -> {
                        val v = result.okValue()
                        v
                    }; is RustResult.Err -> {
                        val err = result.errValue()
                        return RustResult.Err<DirEntry, Error>(From.from(err))
                    } }
                }
                val dent =
                    run {
                        val matchVal1 = DirEntry.fromPath(0, start, false)
                        when (matchVal1) { is RustResult.Ok -> {
                            val v1 = matchVal1.okValue()
                            v1
                        }; is RustResult.Err -> {
                            val err1 = matchVal1.errValue()
                            return RustResult.Err<DirEntry, Error>(From.from(err1))
                        } }
                    }
                when (val matchVal2 = this.handleEntry(dent)) {
                    null -> {}
                    else -> {
                        val result1 = matchVal2
                        return result1
                    }
                }
            }
        }
        while (!this.stackList.isEmpty()) {
            this.depth = this.stackList.len()
            when (val matchVal3 = this.getDeferredDir()) {
                null -> {}
                else -> {
                    val dentry = matchVal3
                    return RustResult.Ok<DirEntry, Error>(dentry)
                }
            }
            if (this.depth > this.opts.maxDepth) {
                // If we've exceeded the max depth, pop the current dir
                // so that we don't descend.
                this.pop()
                continue
            }
            // Unwrap is safe here because we've verified above that
            // `self.stackList` is not empty
            val next = (this.stackList.last() ?: error("BUG: stack should be non-empty")).next()
            when (next) {
                null -> this.pop()
                is RustResult.Err -> {
                    val err2 = next.errValue()
                    return RustResult.Err<DirEntry, Error>(err2)
                }
                is RustResult.Ok -> {
                    val dent1 = next.okValue()
                    when (val matchVal4 = this.handleEntry(dent1)) {
                        null -> {}
                        else -> {
                            val result2 = matchVal4
                            return result2
                        }
                    }
                }
            }
        }
        if (this.opts.contentsFirst) {
            this.depth = this.stackList.len()
            when (val matchVal5 = this.getDeferredDir()) {
                null -> {}
                else -> {
                    val dentry1 = matchVal5
                    return RustResult.Ok<DirEntry, Error>(dentry1)
                }
            }
        }
        return null
    }

    /**
     * Skips the current directory.
     *
     * This causes the iterator to stop traversing the contents of the least
     * recently yielded directory. This means any remaining entries in that
     * directory will be skipped (including sub-directories).
     *
     * Note that the ergonomics of this method are questionable since it
     * borrows the iterator mutably. Namely, you must write out the looping
     * condition manually. For example, to skip hidden entries efficiently on
     * unix systems:
     *
     * ```kotlin
     * import dent.DirEntry
     * import io.github.kotlinmania.rustlang.core.result.Result as RustResult
     *
     * fun isHidden(entry: DirEntry): Boolean {
     *     return entry.fileName().toStr().map({ s -> s.startsWith(".") }).unwrapOr(false)
     * }
     * var it = WalkDir.new("foo").intoIter()
     * while (true) {
     *     val entry1 = when (val matchVal = it.next()) {
     *         null -> { break }
     *         is RustResult.Err -> {
     *             val err = matchVal.errValue()
     *             error("ERROR: $err")
     *         }
     *         is RustResult.Ok -> {
     *             val entry = matchVal.okValue()
     *             entry
     *         }
     *     }
     *     if (isHidden(entry1)) {
     *         if (entry1.fileType().isDir()) {
     *             it.skipCurrentDir()
     *         }
     *         continue
     *     }
     *     println("${entry1.path().display()}")
     * }
     * ```
     *
     * You may find it more convenient to use the [filterEntry] iterator
     * adapter. (See its documentation for the same example functionality as
     * above.)
     *
     * [filterEntry]: #method.filterEntry
     */
    public open fun skipCurrentDir() {
        if (!this.stackList.isEmpty()) {
            this.pop()
        }
    }

    /**
     * Yields only entries which satisfy the given predicate and skips
     * descending into directories that do not satisfy the given predicate.
     *
     * The predicate is applied to all entries. If the predicate is
     * true, iteration carries on as normal. If the predicate is false, the
     * entry is ignored and if it is a directory, it is not descended into.
     *
     * This is often more convenient to use than [skipCurrentDir]. For
     * example, to skip hidden files and directories efficiently on unix
     * systems:
     *
     * ```kotlin
     * import dent.DirEntry
     * import error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result as RustResult
     *
     * fun isHidden(entry: DirEntry): Boolean {
     *     return entry.fileName().toStr().map({ s -> s.startsWith(".") }).unwrapOr(false)
     * }
     * for (entry in WalkDir.new("foo").intoIter().filterEntry({ e -> !isHidden(e) })) {
     *     println("${when (val tryResult = entry) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Unit, Error>(tryResult.errValue()) }.path().display()}")
     * }
     * return RustResult.Ok<Unit, Error>(Unit)
     * ```
     *
     * Note that the iterator will still yield errors for reading entries that
     * may not satisfy the predicate.
     *
     * Note that entries skipped with [minDepth] and [maxDepth] are not
     * passed to this predicate.
     *
     * Note that if the iterator has `contentsFirst` enabled, then this
     * method is no different than calling the standard `Iterator.filter`
     * method (because directory entries are yielded after they've been
     * descended into).
     *
     * [skipCurrentDir]: #method.skipCurrentDir
     * [minDepth]: struct.WalkDir.html#method.minDepth
     * [maxDepth]: struct.WalkDir.html#method.maxDepth
     */
    public open fun filterEntry(predicate: (DirEntry) -> Boolean): FilterEntry<IntoIter, (DirEntry) -> Boolean> = FilterEntry(it = this, predicate = predicate)

    public open fun handleEntry(dent: DirEntry): Result<DirEntry>? {
        var dent1 = dent
        if (this.opts.followLinks && dent1.fileType().isSymlink()) {
            dent1 = run {
                val matchVal = this.follow(dent1)
                when (matchVal) { is RustResult.Ok -> {
                    val v = matchVal.okValue()
                    v
                }; is RustResult.Err -> {
                    val err = matchVal.errValue()
                    return RustResult.Err<DirEntry, Error>(From.from(err))
                } }
            }
        }
        val isNormalDir = !dent1.fileType().isSymlink() && dent1.isDir()
        if (isNormalDir) {
            if (this.opts.sameFileSystem && dent1.depth() > 0) {
                if (run {
                    val matchVal1 = this.isSameFileSystem(dent1)
                    when (matchVal1) { is RustResult.Ok -> {
                        val v1 = matchVal1.okValue()
                        v1
                    }; is RustResult.Err -> {
                        val err1 = matchVal1.errValue()
                        return RustResult.Err<DirEntry, Error>(From.from(err1))
                    } }
                }) {
                    run {
                        val matchVal2 = this.push(dent1)
                        when (matchVal2) { is RustResult.Ok -> {
                            val v2 = matchVal2.okValue()
                            v2
                        }; is RustResult.Err -> {
                            val err2 = matchVal2.errValue()
                            return RustResult.Err<DirEntry, Error>(From.from(err2))
                        } }
                    }
                }
            } else {
                run {
                    val matchVal3 = this.push(dent1)
                    when (matchVal3) { is RustResult.Ok -> {
                        val v3 = matchVal3.okValue()
                        v3
                    }; is RustResult.Err -> {
                        val err3 = matchVal3.errValue()
                        return RustResult.Err<DirEntry, Error>(From.from(err3))
                    } }
                }
            }
        } else if (dent1.depth() == 0 && dent1.fileType().isSymlink() && this.opts.followRootLinks) {
            // As a special case, if we are processing a root entry, then we
            // always follow it even if it's a symlink and followLinks is
            // false. We are careful to not let this change the semantics of
            // the DirEntry however. Namely, the DirEntry should still respect
            // the followLinks setting. When it's disabled, it should report
            // itself as a symlink. When it's enabled, it should always report
            // itself as the target.
            val md =
                run {
                    val matchVal4 = metadata(dent1.path()).mapErr({ err4 ->
                    Error.fromPath(dent1.depth(), dent1.path().toPathBuf(), err4)
                })
                    when (matchVal4) { is RustResult.Ok -> {
                        val v4 = matchVal4.okValue()
                        v4
                    }; is RustResult.Err -> {
                        val err4 = matchVal4.errValue()
                        return RustResult.Err<DirEntry, Error>(From.from(err4))
                    } }
                }
            if (md.fileType().isDir()) {
                run {
                    val matchVal5 = this.push(dent1)
                    when (matchVal5) { is RustResult.Ok -> {
                        val v5 = matchVal5.okValue()
                        v5
                    }; is RustResult.Err -> {
                        val err5 = matchVal5.errValue()
                        return RustResult.Err<DirEntry, Error>(From.from(err5))
                    } }
                }
            }
        }
        return if (isNormalDir && this.opts.contentsFirst) {
            this.deferredDirs.push(dent1)
            null
        } else if (this.skippable()) {
            null
        } else {
            RustResult.Ok<DirEntry, Error>(dent1)
        }
    }

    public open fun getDeferredDir(): DirEntry? {
        if (this.opts.contentsFirst) {
            if (this.depth < this.deferredDirs.len()) {
                // Unwrap is safe here because we've guaranteed that
                // `self.deferredDirs.len()` can never be less than 1
                val deferred: DirEntry = (this.deferredDirs.pop() ?: error("BUG: deferred_dirs should be non-empty"))
                if (!this.skippable()) {
                    return deferred
                }
            }
        }
        return null
    }

    public open fun push(dent: DirEntry): Result<Unit> {
        // Make room for another open file descriptor if we've hit the max.
        val free = this.stackList.len().checkedSub(this.oldestOpened)!!
        if (free == this.opts.maxOpen) {
            this.stackList.get(this.oldestOpened).close()
        }
        // Open a handle to reading the directory's entries.
        val rd =
            readDir(dent.path()).mapErr({ err ->
                Error.fromPath(this.depth, dent.path().toPathBuf(), err)
            })
        var list: DirList = DirList.Opened(depth = this.depth, it = rd)
        when (val matchVal = this.opts.sorter) {
            null -> {}
            else -> {
                val cmp = matchVal
                val entries = list.collect()
                entries.sortBy({ a, b -> run {
                    val matchVal1 = Pair(a, b)
                    when {
                        matchVal1.first is RustResult.Ok && matchVal1.second is RustResult.Ok -> {
                            val a1 = matchVal1.first.okValue()
                            val b1 = matchVal1.second.okValue()
                            cmp(a1, b1)
                        }
                        matchVal1.first is RustResult.Err && matchVal1.second is RustResult.Err -> Ordering.Equal
                        matchVal1.first is RustResult.Ok && matchVal1.second is RustResult.Err -> Ordering.Greater
                        else -> Ordering.Less
                    }
                } })
                list = DirList.Closed(entries.intoIter())
            }
        }
        if (this.opts.followLinks) {
            val ancestor = when (val tryResult = Ancestor.new(dent).mapErr({ err -> Error.fromIo(this.depth, err) })) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Unit, Error>(tryResult.errValue()) }
            this.stackPath.push(ancestor)
        }
        // We push this after stackPath since creating the Ancestor can fail.
        // If it fails, then we return the error and won't descend.
        this.stackList.push(list)
        // If we had to close out a previous directory stream, then we need to
        // increment our index the oldest still-open stream. We do this only
        // after adding to our stack, in order to ensure that the oldestOpened
        // index remains valid. The worst that can happen is that an already
        // closed stream will be closed again, which is a no-op.
        //
        // We could move the close of the stream above into this if-body, but
        // then we would have more than the maximum number of file descriptors
        // open at a particular point in time.
        if (free == this.opts.maxOpen) {
            // Unwrap is safe here because self.oldestOpened is guaranteed to
            // never be greater than `self.stackList.len()`, which implies
            // that the subtraction won't underflow and that adding 1 will
            // never overflow.
            this.oldestOpened = this.oldestOpened.checkedAdd(1)!!
        }
        return RustResult.Ok<Unit, Error>(Unit)
    }

    public open fun pop() {
        (this.stackList.pop() ?: error("BUG: cannot pop from empty stack"))
        if (this.opts.followLinks) {
            (this.stackPath.pop() ?: error("BUG: list/path stacks out of sync"))
        }
        // If everything in the stack is already closed, then there is
        // room for at least one more open descriptor and it will
        // always be at the top of the stack.
        this.oldestOpened = min(this.oldestOpened, this.stackList.len())
    }

    public open fun follow(dent: DirEntry): Result<DirEntry> {
        var dent1 = dent
        dent1 = when (val tryResult = DirEntry.fromPath(this.depth, dent1.path().toPathBuf(), true)) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<DirEntry, Error>(tryResult.errValue()) }
        // The only way a symlink can cause a loop is if it points
        // to a directory. Otherwise, it always points to a leaf
        // and we can omit any loop checks.
        if (dent1.isDir()) {
            when (val tryResult = this.checkLoop(dent1.path())) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<DirEntry, Error>(tryResult.errValue()) }
        }
        return RustResult.Ok<DirEntry, Error>(dent1)
    }

    public open fun checkLoop(child: Path): Result<Unit> {
        val hchild = when (val tryResult = Handle.fromPath(child).mapErr({ err -> Error.fromIo(this.depth, err) })) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Unit, Error>(tryResult.errValue()) }
        for (ancestor in ArrayDeque(this.stackPath.asSlice()).asReversed()) {
            val isSame = when (val tryResult = ancestor.isSame(hchild).mapErr({ err -> Error.fromIo(this.depth, err) })) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Unit, Error>(tryResult.errValue()) }
            if (isSame) {
                return RustResult.Err<Unit, Error>(Error.fromLoop(this.depth, ancestor.path, child))
            }
        }
        return RustResult.Ok<Unit, Error>(Unit)
    }

    public open fun isSameFileSystem(dent: DirEntry): Result<Boolean> {
        val dentDevice = when (val tryResult = deviceNum(dent.path()).mapErr({ err -> Error.fromEntry(dent, err) })) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Boolean, Error>(tryResult.errValue()) }
        return RustResult.Ok<Boolean, Error>((this.rootDevice?.let({ d -> d == dentDevice }) ?: error("BUG: called is_same_file_system without root device")))
    }

    public open fun skippable(): Boolean = this.depth < this.opts.minDepth || this.depth > this.opts.maxDepth

    public companion object {
        public operator fun invoke(
            opts: WalkDirOptions,
            start: PathBuf?,
            stackList: Vec<DirList, Global>,
            stackPath: Vec<Ancestor, Global>,
            oldestOpened: Int,
            depth: Int,
            deferredDirs: Vec<DirEntry, Global>,
            rootDevice: ULong?,
        ): IntoIter = IntoIter(
            opts = opts,
            start = start,
            stackListCtorArg = stackList,
            stackPathCtorArg = stackPath,
            oldestOpened = oldestOpened,
            depth = depth,
            deferredDirsCtorArg = deferredDirs,
            rootDevice = rootDevice,
        )
    }
}

/**
 * An ancestor is an item in the directory tree traversed by walkdir, and is
 * used to check for loops in the tree when traversing symlinks.
 */
public open class Ancestor(
    /**
     * The path of this ancestor.
     */
    public var path: PathBuf,
    /**
     * An open file to this ancesor. This is only used on Windows where
     * opening a file handle appears to be quite expensive, so we choose to
     * cache it. This comes at the cost of not respecting the file descriptor
     * limit set by the user.
     */
    public var handle: Handle,
) {
    /**
     * Returns true if and only if the given open file handle corresponds to
     * the same directory as this ancestor.
     */
    public open fun isSame(child: Handle): io.github.kotlinmania.rustlang.core.io.error.Result<Boolean> {
        return RustResult.Ok<Boolean, io.github.kotlinmania.rustlang.core.io.error.Error>(child == when (val tryResult = Handle.fromPath(this.path)) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Boolean, io.github.kotlinmania.rustlang.core.io.error.Error>(tryResult.errValue()) })
    }

    public companion object {
        /**
         * Create a new ancestor from the given directory path.
         */
        public fun new(dent: DirEntry): io.github.kotlinmania.rustlang.core.io.error.Result<Ancestor> = RustResult.Ok<Ancestor, io.github.kotlinmania.rustlang.core.io.error.Error>(Ancestor(path = dent.path().toPathBuf()))
    }
}

/**
 * A recursive directory iterator that skips entries.
 *
 * Values of this type are created by calling [filterEntry] on an
 * `IntoIter`, which is formed by calling [intoIter] on a `WalkDir`.
 *
 * Directories that fail the predicate `P` are skipped. Namely, they are
 * never yielded and never descended into.
 *
 * Entries that are skipped with the [minDepth] and [maxDepth] options
 * are not passed through this filter.
 *
 * If opening a handle to a directory resulted in an error, then it is yielded
 * and no corresponding call to the predicate is made.
 *
 * Type parameter `I` refers to the underlying iterator and `P` refers to the
 * predicate, which is usually `FnMut(DirEntry) -> Boolean`.
 *
 * [filterEntry]: struct.IntoIter.html#method.filterEntry
 * [intoIter]: struct.WalkDir.html#intoIter.v
 * [minDepth]: struct.WalkDir.html#method.minDepth
 * [maxDepth]: struct.WalkDir.html#method.maxDepth
 */
public open class FilterEntry<I, P>(
    public var it: I,
    public var predicate: P,
) {
    public companion object
}

/**
 * Advances the iterator and returns the next value.
 *
 * # Errors
 *
 * If the iterator fails to retrieve the next value, this method returns
 * an error value. The error will be wrapped in an `Option.Some`.
 */
public fun (FilterEntry<IntoIter, (DirEntry) -> Boolean>).next(): Result<DirEntry>? {
    while (true) {
        val dent =
            when (val matchVal = this.it.next()) {
                null -> { return null }
                else -> {
                    val result = matchVal
                    when (result) { is RustResult.Ok -> {
                        val v = result.okValue()
                        v
                    }; is RustResult.Err -> {
                        val err = result.errValue()
                        return RustResult.Err<DirEntry, Error>(From.from(err))
                    } }
                }
            }
        if (!(this.predicate)(dent)) {
            if (dent.isDir()) {
                this.it.skipCurrentDir()
            }
            continue
        }
        return RustResult.Ok<DirEntry, Error>(dent)
    }
}

/**
 * Yields only entries which satisfy the given predicate and skips
 * descending into directories that do not satisfy the given predicate.
 *
 * The predicate is applied to all entries. If the predicate is
 * true, iteration carries on as normal. If the predicate is false, the
 * entry is ignored and if it is a directory, it is not descended into.
 *
 * This is often more convenient to use than [skipCurrentDir]. For
 * example, to skip hidden files and directories efficiently on unix
 * systems:
 *
 * ```kotlin
 * import dent.DirEntry
 * import error.Error
 * import io.github.kotlinmania.rustlang.core.result.Result as RustResult
 *
 * fun isHidden(entry: DirEntry): Boolean {
 *     return entry.fileName().toStr().map({ s -> s.startsWith(".") }).unwrapOr(false)
 * }
 * for (entry in WalkDir.new("foo").intoIter().filterEntry({ e -> !isHidden(e) })) {
 *     println("${when (val tryResult = entry) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<Unit, Error>(tryResult.errValue()) }.path().display()}")
 * }
 * return RustResult.Ok<Unit, Error>(Unit)
 * ```
 *
 * Note that the iterator will still yield errors for reading entries that
 * may not satisfy the predicate.
 *
 * Note that entries skipped with [minDepth] and [maxDepth] are not
 * passed to this predicate.
 *
 * Note that if the iterator has `contentsFirst` enabled, then this
 * method is no different than calling the standard `Iterator.filter`
 * method (because directory entries are yielded after they've been
 * descended into).
 *
 * [skipCurrentDir]: #method.skipCurrentDir
 * [minDepth]: struct.WalkDir.html#method.minDepth
 * [maxDepth]: struct.WalkDir.html#method.maxDepth
 */
public fun (FilterEntry<IntoIter, (DirEntry) -> Boolean>).filterEntry(predicate: (DirEntry) -> Boolean): FilterEntry<FilterEntry<IntoIter, (DirEntry) -> Boolean>, (DirEntry) -> Boolean> = FilterEntry(it = this, predicate = predicate)

/**
 * Skips the current directory.
 *
 * This causes the iterator to stop traversing the contents of the least
 * recently yielded directory. This means any remaining entries in that
 * directory will be skipped (including sub-directories).
 *
 * Note that the ergonomics of this method are questionable since it
 * borrows the iterator mutably. Namely, you must write out the looping
 * condition manually. For example, to skip hidden entries efficiently on
 * unix systems:
 *
 * ```kotlin
 * import dent.DirEntry
 * import io.github.kotlinmania.rustlang.core.result.Result as RustResult
 *
 * fun isHidden(entry: DirEntry): Boolean {
 *     return entry.fileName().toStr().map({ s -> s.startsWith(".") }).unwrapOr(false)
 * }
 * var it = WalkDir.new("foo").intoIter()
 * while (true) {
 *     val entry1 = when (val matchVal = it.next()) {
 *         null -> { break }
 *         is RustResult.Err -> {
 *             val err = matchVal.errValue()
 *             error("ERROR: $err")
 *         }
 *         is RustResult.Ok -> {
 *             val entry = matchVal.okValue()
 *             entry
 *         }
 *     }
 *     if (isHidden(entry1)) {
 *         if (entry1.fileType().isDir()) {
 *             it.skipCurrentDir()
 *         }
 *         continue
 *     }
 *     println("${entry1.path().display()}")
 * }
 * ```
 *
 * You may find it more convenient to use the [filterEntry] iterator
 * adapter. (See its documentation for the same example functionality as
 * above.)
 *
 * [filterEntry]: #method.filterEntry
 */
public fun (FilterEntry<IntoIter, (DirEntry) -> Boolean>).skipCurrentDir() {
    this.it.skipCurrentDir()
}
