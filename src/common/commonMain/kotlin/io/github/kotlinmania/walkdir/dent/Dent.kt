// port-lint: source dent.rs
package io.github.kotlinmania.walkdir.dent

import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.std.ffi.OsStr
import io.github.kotlinmania.rustlang.std.fs.FileType
import io.github.kotlinmania.rustlang.std.fs.Metadata
import io.github.kotlinmania.rustlang.std.fs.metadata
import io.github.kotlinmania.rustlang.std.fs.symlinkMetadata
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.walkdir.Result
import io.github.kotlinmania.walkdir.error.Error
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

/**
 * A directory entry.
 *
 * This is the type of value that is yielded from the iterators defined in
 * this crate.
 *
 * On Unix systems, this type implements the [DirEntryExt] trait, which
 * provides efficient access to the inode number of the directory entry.
 *
 * # Differences with `std.fs.DirEntry`
 *
 * This type mostly mirrors the type by the same name in [std.fs]. There
 * are some differences however:
 *
 * * All recursive directory iterators must inspect the entry's type.
 * Therefore, the value is stored and its access is guaranteed to be cheap and
 * successful.
 * * [path] and [fileName] return borrowed variants.
 * * If [followLinks] was enabled on the originating iterator, then all
 * operations except for [path] operate on the link target. Otherwise, all
 * operations operate on the symbolic link.
 *
 * [std.fs]: https://doc.rust-lang.org/stable/std/fs/index.html
 * [path]: #method.path
 * [fileName]: #method.fileName
 * [followLinks]: struct.WalkDir.html#method.followLinks
 * [DirEntryExt]: trait.DirEntryExt.html
 */
public open class DirEntry(
    /**
     * The path as reported by the [fs.ReadDir] iterator (even if it's a
     * symbolic link).
     *
     * [fs.ReadDir]: https://doc.rust-lang.org/stable/std/fs/struct.ReadDir.html
     */
    internal var path: PathBuf,
    /**
     * The file type. Necessary for recursive iteration, so store it.
     */
    public var ty: FileType,
    /**
     * Is set when this entry was created from a symbolic link and the user
     * expects the iterator to follow symbolic links.
     */
    public var followLink: Boolean,
    /**
     * The depth at which this entry was generated relative to the root.
     */
    internal var depth: Int,
    /**
     * The underlying inode number (Unix only).
     */
    internal var ino: ULong,
    /**
     * The underlying metadata (Windows only). We store this on Windows
     * because this comes for free while reading a directory.
     *
     * We use this to determine whether an entry is a directory or not, which
     * works around a bug in Rust's standard library:
     * https://github.com/rust-lang/rust/issues/46484
     */
    internal var metadata: Metadata,
) : DirEntryExt {
    /**
     * The full path that this entry represents.
     *
     * The full path is created by joining the parents of this entry up to the
     * root initially given to [WalkDir.new] with the file name of this
     * entry.
     *
     * Note that this *always* returns the path reported by the underlying
     * directory entry, even when symbolic links are followed. To get the
     * target path, use [pathIsSymlink] to (cheaply) check if this entry
     * corresponds to a symbolic link, and [std.fs.readLink] to resolve
     * the target.
     *
     * [WalkDir.new]: struct.WalkDir.html#method.new
     * [pathIsSymlink]: struct.DirEntry.html#method.pathIsSymlink
     * [std.fs.readLink]: https://doc.rust-lang.org/stable/std/fs/fn.readLink.html
     */
    public open fun path(): Path = this.path

    /**
     * The full path that this entry represents.
     *
     * Analogous to [path], but moves ownership of the path.
     *
     * [path]: struct.DirEntry.html#method.path
     */
    public open fun intoPath(): PathBuf = this.path

    /**
     * Returns `true` if and only if this entry was created from a symbolic
     * link. This is unaffected by the [followLinks] setting.
     *
     * When `true`, the value returned by the [path] method is a
     * symbolic link name. To get the full target path, you must call
     * [std.fs.readLink].
     *
     * [path]: struct.DirEntry.html#method.path
     * [followLinks]: struct.WalkDir.html#method.followLinks
     * [std.fs.readLink]: https://doc.rust-lang.org/stable/std/fs/fn.readLink.html
     */
    public open fun pathIsSymlink(): Boolean = this.ty.isSymlink() || this.followLink

    /**
     * Return the metadata for the file that this entry points to.
     *
     * This will follow symbolic links if and only if the [WalkDir] value
     * has [followLinks] enabled.
     *
     * # Platform behavior
     *
     * This always calls [std.fs.symlinkMetadata].
     *
     * If this entry is a symbolic link and [followLinks] is enabled, then
     * [std.fs.metadata] is called instead.
     *
     * # Errors
     *
     * Similar to [std.fs.metadata], returns errors for path values that
     * the program does not have permissions to access or if the path does not
     * exist.
     *
     * [WalkDir]: struct.WalkDir.html
     * [followLinks]: struct.WalkDir.html#method.followLinks
     * [std.fs.metadata]: https://doc.rust-lang.org/std/fs/fn.metadata.html
     * [std.fs.symlinkMetadata]: https://doc.rust-lang.org/stable/std/fs/fn.symlinkMetadata.html
     */
    public open fun metadata(): Result<Metadata> = this.metadataInternal()

    public open fun metadataInternal(): Result<Metadata> =
        if (this.followLink) {
            metadata(this.path)
        } else {
            symlinkMetadata(this.path)
        }.mapErr({ err -> Error.fromEntry(this, err) })

    /**
     * Return the file type for the file that this entry points to.
     *
     * If this is a symbolic link and [followLinks] is `true`, then this
     * returns the type of the target.
     *
     * This never makes any system calls.
     *
     * [followLinks]: struct.WalkDir.html#method.followLinks
     */
    public open fun fileType(): FileType = this.ty

    /**
     * Return the file name of this entry.
     *
     * If this entry has no file name (e.g., `/`), then the full path is
     * returned.
     */
    public open fun fileName(): OsStr = this.path.fileName().unwrapOrElse({ this.path.asOsStr() })

    /**
     * Returns the depth at which this entry was created relative to the root.
     *
     * The smallest depth is `0` and always corresponds to the path given
     * to the `new` function on `WalkDir`. Its direct descendents have depth
     * `1`, and their descendents have depth `2`, and so on.
     */
    public open fun depth(): Int = this.depth

    /**
     * Returns true if and only if this entry points to a directory.
     */
    public open fun isDir(): Boolean = this.ty.isDir()

    public open fun clone(): DirEntry = DirEntry(path = this.path.clone(), ty = this.ty, followLink = this.followLink, depth = this.depth)

    public open fun fmt(f: StringBuilder): RustResult<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { f.append("DirEntry(${this.path})"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    /**
     * Returns the underlying `dIno` field in the contained `dirent`
     * structure.
     */
    public override fun ino(): ULong = this.ino

    public companion object {
        public fun fromEntry(depth: Int, ent: io.github.kotlinmania.rustlang.std.fs.DirEntry): Result<DirEntry> {
            val ty = when (val tryResult = ent.fileType().mapErr({ err -> Error.fromPath(depth, ent.path(), err) })) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err(tryResult.errValue()) }
            return RustResult.Ok(DirEntry(path = ent.path(), ty = ty, followLink = false, depth = depth))
        }

        public fun fromPath(depth: Int, pb: PathBuf, follow: Boolean): Result<DirEntry> {
            val md =
                if (follow) {
                    when (val tryResult = metadata(pb).mapErr({ err -> Error.fromPath(depth, pb.clone(), err) })) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err(tryResult.errValue()) }
                } else {
                    when (val tryResult = symlinkMetadata(pb).mapErr({ err -> Error.fromPath(depth, pb.clone(), err) })) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err(tryResult.errValue()) }
                }
            return RustResult.Ok(DirEntry(path = pb, ty = md.fileType(), followLink = follow, depth = depth))
        }
    }
}

/**
 * Unix-specific extension methods for `walkdir.DirEntry`
 */
public interface DirEntryExt {
    /**
     * Returns the underlying `dIno` field in the contained `dirent`
     * structure.
     */
    public fun ino(): ULong
}
