// port-lint: tests tests/util.rs
package io.github.kotlinmania.walkdir.tests.util

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.cmp.cmp
import io.github.kotlinmania.rustlang.core.sync.atomic.AtomicUsize
import io.github.kotlinmania.rustlang.core.sync.atomic.AtomicUsizeInit
import io.github.kotlinmania.rustlang.core.sync.atomic.Ordering
import io.github.kotlinmania.rustlang.core.sync.atomic.fetchAdd
import io.github.kotlinmania.rustlang.std.fs.File
import io.github.kotlinmania.rustlang.std.fs.createDirAll
import io.github.kotlinmania.rustlang.std.fs.removeDirAll
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.walkdir.dent.DirEntry
import io.github.kotlinmania.walkdir.error.Error
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A convenient result type alias.
 */
public typealias Result<T> = io.github.kotlinmania.rustlang.core.result.Result<T, io.github.kotlinmania.rustlang.core.error.Error>

/**
 * The result of running a recursive directory iterator on a single directory.
 */
public open class RecursiveResults(
    internal var ents: Vec<DirEntry, Global>,
    internal var errs: Vec<Error, Global>,
) {
    /**
     * Return all of the errors encountered during traversal.
     */
    public open fun errs(): List<Error> = this.errs

    /**
     * Assert that no errors have occurred.
     */
    public open fun assertNoErrors() {
        check(this.errs.isEmpty()) { "expected to find no errors, but found: ${this.errs}" }
    }

    /**
     * Return all the successfully retrieved directory entries in the order
     * in which they were retrieved.
     */
    public open fun ents(): List<DirEntry> = this.ents

    /**
     * Return all paths from all successfully retrieved directory entries.
     *
     * This does not include paths that correspond to an error.
     */
    public open fun paths(): Vec<PathBuf, Global> = Vec.from(this.ents.map({ d -> d.path().toPathBuf() }).toList())

    /**
     * Return all the successfully retrieved directory entries, sorted
     * lexicographically by their full file path.
     */
    public open fun sortedEnts(): Vec<DirEntry, Global> {
        val ents = this.ents.clone()
        ents.sortBy({ e1, e2 -> e1.path().cmp(e2.path()) })
        return ents
    }

    /**
     * Return all paths from all successfully retrieved directory entries,
     * sorted lexicographically.
     *
     * This does not include paths that correspond to an error.
     */
    public open fun sortedPaths(): Vec<PathBuf, Global> = Vec.from(this.sortedEnts().map({ d -> d.intoPath() }).toList())

    public companion object
}

/**
 * A helper for managing a directory in which to run tests.
 *
 * When manipulating paths within this directory, paths are interpreted
 * relative to this directory.
 */
public open class Dir(
    public var dir: TempDir,
) {
    /**
     * Return the path to this directory.
     */
    public open fun path(): Path = this.dir.path()

    /**
     * Return a path joined to the path to this directory.
     */
    public open fun join(path: Path): PathBuf = this.path().join(path)

    /**
     * Run the given iterator and return the result as a distinct collection
     * of directory entries and errors.
     */
    public open fun <I> runRecursive(it: I): RecursiveResults where I : Iterable<io.github.kotlinmania.rustlang.core.result.Result<DirEntry, Error>> {
        val results = RecursiveResults(ents = Vec.new<DirEntry>(), errs = Vec.new<Error>())
        for (result in it) {
            when (result) { is RustResult.Ok -> {
                val ent = result.okValue()
                results.ents.push(ent)
            }; is RustResult.Err -> {
                val err = result.errValue()
                results.errs.push(err)
            } }
        }
        return results
    }

    /**
     * Create a directory at the given path, while creating all intermediate
     * directories as needed.
     */
    public open fun mkdirp(path: Path) {
        val full = this.join(path)
        createDirAll(full).mapErr({ e ->
            Box.from(RustAllocString.from("failed to create directory ${full.display()}: $e"))
        }).unwrap()
    }

    /**
     * Create an empty file at the given path. All ancestor directories must
     * already exists.
     */
    public open fun touch(path: Path) {
        val full = this.join(path)
        File.create(full).mapErr({ e ->
            Box.from(RustAllocString.from("failed to create file ${full.display()}: $e"))
        }).unwrap()
    }

    /**
     * Create empty files at the given paths. All ancestor directories must
     * already exists.
     */
    public open fun touchAll(paths: List<Path>) {
        for (p in paths) {
            this.touch(p)
        }
    }

    /**
     * Create a file symlink to the given src with the given link name.
     */
    public open fun symlinkFile(src: Path, linkName: Path) {
        fun imp(src1: Path, linkName1: Path): io.github.kotlinmania.rustlang.core.io.error.Result<Unit> = symlinkFile(src1, linkName1)
        val (src1, linkName1) = Pair(this.join(src), this.join(linkName))
        imp(src1, linkName1).mapErr({ e ->
            Box.from(RustAllocString.from("failed to symlink file ${src1.display()} with target ${linkName1.display()}: $e"))
        }).unwrap()
    }

    /**
     * Create a directory symlink to the given src with the given link name.
     */
    public open fun symlinkDir(src: Path, linkName: Path) {
        fun imp(src1: Path, linkName1: Path): io.github.kotlinmania.rustlang.core.io.error.Result<Unit> = symlinkDir(src1, linkName1)
        val (src1, linkName1) = Pair(this.join(src), this.join(linkName))
        imp(src1, linkName1).mapErr({ e ->
            Box.from(RustAllocString.from("failed to symlink directory ${src1.display()} with target ${linkName1.display()}: $e"))
        }).unwrap()
    }

    public companion object {
        /**
         * Create a new empty temporary directory.
         */
        public fun tmp(): Dir {
            val dir = TempDir.new().unwrap()
            return Dir(dir = dir)
        }
    }
}

/**
 * A simple wrapper for creating a temporary directory that is automatically
 * deleted when it's dropped.
 *
 * We use this in lieu of tempfile because tempfile brings in too many
 * dependencies.
 */
public open class TempDir(
    public var value: PathBuf,
) : AutoCloseable {
    public var field0: PathBuf
        get() = value
        set(v) {
            value = v
        }

    override fun close() {
        this.drop()
    }

    public open fun drop() {
        removeDirAll(this.value).unwrap()
    }

    /**
     * Return the underlying path to this temporary directory.
     */
    public open fun path(): Path = this.value

    public companion object {
        /**
         * Create a new empty temporary directory under the system's configured
         * temporary directory.
         */
        public fun new(): Result<TempDir> {
            val TRIES: Int = 100
            val COUNTER: AtomicUsize = ATOMIC_USIZE_INIT
            val tmpdir = io.github.kotlinmania.rustlang.std.env.TempDir()
            for (unused in 0 until TRIES) {
                val count = COUNTER.fetchAdd(1, Ordering.SeqCst)
                val path = tmpdir.join("rust-walkdir").join(count.toString())
                if (path.isDir()) {
                    continue
                }
                when (val tryResult = createDirAll(path).mapErr({ e ->
                    Box.from(RustAllocString.from("failed to create ${path.display()}: $e"))
                })) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err<TempDir, io.github.kotlinmania.rustlang.core.error.Error>(tryResult.errValue()) }
                return RustResult.Ok<TempDir, io.github.kotlinmania.rustlang.core.error.Error>(TempDir(path))
            }
            return RustResult.Err<TempDir, io.github.kotlinmania.rustlang.core.error.Error>(Box.from(RustAllocString.from("failed to create temp dir after $TRIES tries")))
        }
    }
}

private const val ERR_TEMPLATE: String = "Box.<dyn error.Error + Send + Sync>.from(format(\$(\$tt) *))"

/**
 * Create an error from a format-like syntax.
 */

public fun err(tt: String = ""): String =
    ERR_TEMPLATE.replace("\$tt", tt)
