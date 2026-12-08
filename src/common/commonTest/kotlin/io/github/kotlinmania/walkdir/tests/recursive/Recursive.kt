// port-lint: tests tests/recursive.rs
package io.github.kotlinmania.walkdir.tests.recursive

import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.cmp.cmp
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.std.fs.readLink
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.walkdir.FilterEntry
import io.github.kotlinmania.walkdir.IntoIter
import io.github.kotlinmania.walkdir.WalkDir
import io.github.kotlinmania.walkdir.tests.util.Dir

public fun interface FnCallback {
    public operator fun invoke()
}

public class RecursiveTests {
    @kotlin.test.Test
    public fun sendSyncTraits() {
        fun <T> assertSend() {}
        fun <T> assertSync() {}
        assertSend<WalkDir>()
        assertSync<WalkDir>()
        assertSend<IntoIter>()
        assertSync<IntoIter>()
        assertSend<FilterEntry<IntoIter, UByte>>()
        assertSync<FilterEntry<IntoIter, UByte>>()
    }

    @kotlin.test.Test
    public fun empty() {
        val dir = Dir.tmp()
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        check(1 == r.ents().size)
        val ent = r.ents()[0]
        check(ent.fileType().isDir())
        check(!ent.pathIsSymlink())
        check(0 == ent.depth())
        check(dir.path() == ent.path())
        check(dir.path().fileName().unwrap() == ent.fileName())
    }

    @kotlin.test.Test
    public fun emptyFollow() {
        val dir = Dir.tmp()
        val wd = WalkDir.new(dir.path()).followLinks(true)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        check(1 == r.ents().size)
        val ent = r.ents()[0]
        check(ent.fileType().isDir())
        check(!ent.pathIsSymlink())
        check(0 == ent.depth())
        check(dir.path() == ent.path())
        check(dir.path().fileName().unwrap() == ent.fileName())
    }

    @kotlin.test.Test
    public fun emptyFile() {
        val dir = Dir.tmp()
        dir.touch("a")
        val wd = WalkDir.new(dir.path().join("a"))
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        check(1 == r.ents().size)
        val ent = r.ents()[0]
        check(ent.fileType().isFile())
        check(!ent.pathIsSymlink())
        check(0 == ent.depth())
        check(dir.join("a") == ent.path())
        check("a" == ent.fileName())
    }

    @kotlin.test.Test
    public fun emptyFileFollow() {
        val dir = Dir.tmp()
        dir.touch("a")
        val wd = WalkDir.new(dir.path().join("a")).followLinks(true)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        check(1 == r.ents().size)
        val ent = r.ents()[0]
        check(ent.fileType().isFile())
        check(!ent.pathIsSymlink())
        check(0 == ent.depth())
        check(dir.join("a") == ent.path())
        check("a" == ent.fileName())
    }

    @kotlin.test.Test
    public fun oneDir() {
        val dir = Dir.tmp()
        dir.mkdirp("a")
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val ents = r.ents()
        check(2 == ents.size)
        val ent = ents[1]
        check(dir.join("a") == ent.path())
        check(1 == ent.depth())
        check("a" == ent.fileName())
        check(ent.fileType().isDir())
    }

    @kotlin.test.Test
    public fun oneFile() {
        val dir = Dir.tmp()
        dir.touch("a")
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val ents = r.ents()
        check(2 == ents.size)
        val ent = ents[1]
        check(dir.join("a") == ent.path())
        check(1 == ent.depth())
        check("a" == ent.fileName())
        check(ent.fileType().isFile())
    }

    @kotlin.test.Test
    public fun oneDirOneFile() {
        val dir = Dir.tmp()
        dir.mkdirp("foo")
        dir.touch("foo/a")
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("foo"), dir.join("foo").join("a")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun manyFiles() {
        val dir = Dir.tmp()
        dir.mkdirp("foo")
        dir.touchAll(listOf("foo/a", "foo/b", "foo/c"))
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("foo"), dir.join("foo").join("a"), dir.join("foo").join("b"), dir.join("foo").join("c")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun manyDirs() {
        val dir = Dir.tmp()
        dir.mkdirp("foo/a")
        dir.mkdirp("foo/b")
        dir.mkdirp("foo/c")
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("foo"), dir.join("foo").join("a"), dir.join("foo").join("b"), dir.join("foo").join("c")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun manyMixed() {
        val dir = Dir.tmp()
        dir.mkdirp("foo/a")
        dir.mkdirp("foo/c")
        dir.mkdirp("foo/e")
        dir.touchAll(listOf("foo/b", "foo/d", "foo/f"))
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("foo"), dir.join("foo").join("a"), dir.join("foo").join("b"), dir.join("foo").join("c"), dir.join("foo").join("d"), dir.join("foo").join("e"), dir.join("foo").join("f")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun nested() {
        val nested = PathBuf.from("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v/w/x/y/z")
        val dir = Dir.tmp()
        dir.mkdirp(nested)
        dir.touch(nested.join("A"))
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("a"), dir.join("a/b"), dir.join("a/b/c"), dir.join("a/b/c/d"), dir.join("a/b/c/d/e"), dir.join("a/b/c/d/e/f"), dir.join("a/b/c/d/e/f/g"), dir.join("a/b/c/d/e/f/g/h"), dir.join("a/b/c/d/e/f/g/h/i"), dir.join("a/b/c/d/e/f/g/h/i/j"), dir.join("a/b/c/d/e/f/g/h/i/j/k"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v/w"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v/w/x"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v/w/x/y"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v/w/x/y/z"), dir.join(nested).join("A")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun nestedSmallMaxOpen() {
        val nested = PathBuf.from("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v/w/x/y/z")
        val dir = Dir.tmp()
        dir.mkdirp(nested)
        dir.touch(nested.join("A"))
        val wd = WalkDir.new(dir.path()).maxOpen(1)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("a"), dir.join("a/b"), dir.join("a/b/c"), dir.join("a/b/c/d"), dir.join("a/b/c/d/e"), dir.join("a/b/c/d/e/f"), dir.join("a/b/c/d/e/f/g"), dir.join("a/b/c/d/e/f/g/h"), dir.join("a/b/c/d/e/f/g/h/i"), dir.join("a/b/c/d/e/f/g/h/i/j"), dir.join("a/b/c/d/e/f/g/h/i/j/k"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v/w"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v/w/x"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v/w/x/y"), dir.join("a/b/c/d/e/f/g/h/i/j/k/l/m/n/o/p/q/r/s/t/u/v/w/x/y/z"), dir.join(nested).join("A")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun siblings() {
        val dir = Dir.tmp()
        dir.mkdirp("foo")
        dir.mkdirp("bar")
        dir.touchAll(listOf("foo/a", "foo/b"))
        dir.touchAll(listOf("bar/a", "bar/b"))
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("bar"), dir.join("bar").join("a"), dir.join("bar").join("b"), dir.join("foo"), dir.join("foo").join("a"), dir.join("foo").join("b")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun symRootFileNofollow() {
        val dir = Dir.tmp()
        dir.touch("a")
        dir.symlinkFile("a", "a-link")
        val wd = WalkDir.new(dir.join("a-link"))
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val ents = r.sortedEnts()
        check(1 == ents.len())
        val link = ents.get(0)
        check(dir.join("a-link") == link.path())
        check(link.pathIsSymlink())
        check(dir.join("a") == readLink(link.path()).unwrap())
        check(0 == link.depth())
        check(link.fileType().isSymlink())
        check(!link.fileType().isFile())
        check(!link.fileType().isDir())
        check(link.metadata().unwrap().fileType().isSymlink())
        check(!link.metadata().unwrap().isFile())
        check(!link.metadata().unwrap().isDir())
    }

    @kotlin.test.Test
    public fun symRootFileFollow() {
        val dir = Dir.tmp()
        dir.touch("a")
        dir.symlinkFile("a", "a-link")
        val wd = WalkDir.new(dir.join("a-link")).followLinks(true)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val ents = r.sortedEnts()
        val link = ents.get(0)
        check(dir.join("a-link") == link.path())
        check(link.pathIsSymlink())
        check(dir.join("a") == readLink(link.path()).unwrap())
        check(0 == link.depth())
        check(!link.fileType().isSymlink())
        check(link.fileType().isFile())
        check(!link.fileType().isDir())
        check(!link.metadata().unwrap().fileType().isSymlink())
        check(link.metadata().unwrap().isFile())
        check(!link.metadata().unwrap().isDir())
    }

    @kotlin.test.Test
    public fun brokenSymRootDirNofollowAndRootNofollow() {
        val dir = Dir.tmp()
        dir.symlinkDir("broken", "a-link")
        val wd = WalkDir.new(dir.join("a-link")).followLinks(false).followRootLinks(false)
        val r = dir.runRecursive(wd)
        val ents = r.sortedEnts()
        check(ents.len() == 1)
        val link = ents.get(0)
        check(dir.join("a-link") == link.path())
        check(link.pathIsSymlink())
    }

    @kotlin.test.Test
    public fun brokenSymRootDirFollowAndRootNofollow() {
        val dir = Dir.tmp()
        dir.symlinkDir("broken", "a-link")
        val wd = WalkDir.new(dir.join("a-link")).followLinks(true).followRootLinks(false)
        val r = dir.runRecursive(wd)
        check(r.sortedEnts().isEmpty())
        check(r.errs().size == 1)
    }

    @kotlin.test.Test
    public fun brokenSymRootDirRootIsAlwaysFollowed() {
        val dir = Dir.tmp()
        dir.symlinkDir("broken", "a-link")
        for (followSymlinks in booleanArrayOf(true, false)) {
            val wd = WalkDir.new(dir.join("a-link")).followLinks(followSymlinks)
            val r = dir.runRecursive(wd)
            check(r.sortedEnts().isEmpty())
            check(r.errs().size == 1)
        }
    }

    @kotlin.test.Test
    public fun symRootDirNofollowRootNofollow() {
        val dir = Dir.tmp()
        dir.mkdirp("a")
        dir.symlinkDir("a", "a-link")
        dir.touch("a/zzz")
        val wd = WalkDir.new(dir.join("a-link")).followRootLinks(false)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val ents = r.sortedEnts()
        check(1 == ents.len())
        val link = ents.get(0)
        check(dir.join("a-link") == link.path())
        check(0 == link.depth())
    }

    @kotlin.test.Test
    public fun symRootDirNofollowRootFollow() {
        val dir = Dir.tmp()
        dir.mkdirp("a")
        dir.symlinkDir("a", "a-link")
        dir.touch("a/zzz")
        val wd = WalkDir.new(dir.join("a-link"))
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val ents = r.sortedEnts()
        check(2 == ents.len())
        val link = ents.get(0)
        check(dir.join("a-link") == link.path())
        check(link.pathIsSymlink())
        check(dir.join("a") == readLink(link.path()).unwrap())
        check(0 == link.depth())
        check(link.fileType().isSymlink())
        check(!link.fileType().isFile())
        check(!link.fileType().isDir())
        check(link.metadata().unwrap().fileType().isSymlink())
        check(!link.metadata().unwrap().isFile())
        check(!link.metadata().unwrap().isDir())
        val linkZzz = ents.get(1)
        check(dir.join("a-link").join("zzz") == linkZzz.path())
        check(!linkZzz.pathIsSymlink())
    }

    @kotlin.test.Test
    public fun symRootDirFollow() {
        val dir = Dir.tmp()
        dir.mkdirp("a")
        dir.symlinkDir("a", "a-link")
        dir.touch("a/zzz")
        val wd = WalkDir.new(dir.join("a-link")).followLinks(true)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val ents = r.sortedEnts()
        check(2 == ents.len())
        val link = ents.get(0)
        check(dir.join("a-link") == link.path())
        check(link.pathIsSymlink())
        check(dir.join("a") == readLink(link.path()).unwrap())
        check(0 == link.depth())
        check(!link.fileType().isSymlink())
        check(!link.fileType().isFile())
        check(link.fileType().isDir())
        check(!link.metadata().unwrap().fileType().isSymlink())
        check(!link.metadata().unwrap().isFile())
        check(link.metadata().unwrap().isDir())
        val linkZzz = ents.get(1)
        check(dir.join("a-link").join("zzz") == linkZzz.path())
        check(!linkZzz.pathIsSymlink())
    }

    @kotlin.test.Test
    public fun symFileNofollow() {
        val dir = Dir.tmp()
        dir.touch("a")
        dir.symlinkFile("a", "a-link")
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val ents = r.sortedEnts()
        check(3 == ents.len())
        val (src, link) = Pair(ents.get(1), ents.get(2))
        check(dir.join("a") == src.path())
        check(dir.join("a-link") == link.path())
        check(!src.pathIsSymlink())
        check(link.pathIsSymlink())
        check(dir.join("a") == readLink(link.path()).unwrap())
        check(1 == src.depth())
        check(1 == link.depth())
        check(src.fileType().isFile())
        check(link.fileType().isSymlink())
        check(!link.fileType().isFile())
        check(!link.fileType().isDir())
        check(src.metadata().unwrap().isFile())
        check(link.metadata().unwrap().fileType().isSymlink())
        check(!link.metadata().unwrap().isFile())
        check(!link.metadata().unwrap().isDir())
    }

    @kotlin.test.Test
    public fun symFileFollow() {
        val dir = Dir.tmp()
        dir.touch("a")
        dir.symlinkFile("a", "a-link")
        val wd = WalkDir.new(dir.path()).followLinks(true)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val ents = r.sortedEnts()
        check(3 == ents.len())
        val (src, link) = Pair(ents.get(1), ents.get(2))
        check(dir.join("a") == src.path())
        check(dir.join("a-link") == link.path())
        check(!src.pathIsSymlink())
        check(link.pathIsSymlink())
        check(dir.join("a") == readLink(link.path()).unwrap())
        check(1 == src.depth())
        check(1 == link.depth())
        check(src.fileType().isFile())
        check(!link.fileType().isSymlink())
        check(link.fileType().isFile())
        check(!link.fileType().isDir())
        check(src.metadata().unwrap().isFile())
        check(!link.metadata().unwrap().fileType().isSymlink())
        check(link.metadata().unwrap().isFile())
        check(!link.metadata().unwrap().isDir())
    }

    @kotlin.test.Test
    public fun symDirNofollow() {
        val dir = Dir.tmp()
        dir.mkdirp("a")
        dir.symlinkDir("a", "a-link")
        dir.touch("a/zzz")
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val ents = r.sortedEnts()
        check(4 == ents.len())
        val (src, link) = Pair(ents.get(1), ents.get(3))
        check(dir.join("a") == src.path())
        check(dir.join("a-link") == link.path())
        check(!src.pathIsSymlink())
        check(link.pathIsSymlink())
        check(dir.join("a") == readLink(link.path()).unwrap())
        check(1 == src.depth())
        check(1 == link.depth())
        check(src.fileType().isDir())
        check(link.fileType().isSymlink())
        check(!link.fileType().isFile())
        check(!link.fileType().isDir())
        check(src.metadata().unwrap().isDir())
        check(link.metadata().unwrap().fileType().isSymlink())
        check(!link.metadata().unwrap().isFile())
        check(!link.metadata().unwrap().isDir())
    }

    @kotlin.test.Test
    public fun symDirFollow() {
        val dir = Dir.tmp()
        dir.mkdirp("a")
        dir.symlinkDir("a", "a-link")
        dir.touch("a/zzz")
        val wd = WalkDir.new(dir.path()).followLinks(true)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val ents = r.sortedEnts()
        check(5 == ents.len())
        val (src, link) = Pair(ents.get(1), ents.get(3))
        check(dir.join("a") == src.path())
        check(dir.join("a-link") == link.path())
        check(!src.pathIsSymlink())
        check(link.pathIsSymlink())
        check(dir.join("a") == readLink(link.path()).unwrap())
        check(1 == src.depth())
        check(1 == link.depth())
        check(src.fileType().isDir())
        check(!link.fileType().isSymlink())
        check(!link.fileType().isFile())
        check(link.fileType().isDir())
        check(src.metadata().unwrap().isDir())
        check(!link.metadata().unwrap().fileType().isSymlink())
        check(!link.metadata().unwrap().isFile())
        check(link.metadata().unwrap().isDir())
        val (srcZzz, linkZzz) = Pair(ents.get(2), ents.get(4))
        check(dir.join("a").join("zzz") == srcZzz.path())
        check(dir.join("a-link").join("zzz") == linkZzz.path())
        check(!srcZzz.pathIsSymlink())
        check(!linkZzz.pathIsSymlink())
    }

    @kotlin.test.Test
    public fun symNoloop() {
        val dir = Dir.tmp()
        dir.mkdirp("a/b/c")
        dir.symlinkDir("a", "a/b/c/a-link")
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        // There's no loop if we aren't following symlinks.
        r.assertNoErrors()
        check(5 == r.ents().size)
    }

    @kotlin.test.Test
    public fun symLoopDetect() {
        val dir = Dir.tmp()
        dir.mkdirp("a/b/c")
        dir.symlinkDir("a", "a/b/c/a-link")
        val wd = WalkDir.new(dir.path()).followLinks(true)
        val r = dir.runRecursive(wd)
        val (ents, errs) = Pair(r.sortedEnts(), r.errs())
        check(4 == ents.len())
        check(1 == errs.size)
        val err = errs[0]
        val expected = dir.join("a/b/c/a-link")
        check(expected == err.path())
        val expected1 = dir.join("a")
        check(expected1 == err.loopAncestor())
        check(4 == err.depth())
        check(err.ioError() == null)
    }

    @kotlin.test.Test
    public fun symSelfLoopNoError() {
        val dir = Dir.tmp()
        dir.symlinkFile("a", "a")
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        // No errors occur because even though the symlink points to nowhere, it
        // is never followed, and thus no error occurs.
        r.assertNoErrors()
        check(2 == r.ents().size)
        val ent = r.ents()[1]
        check(dir.join("a") == ent.path())
        check(ent.pathIsSymlink())
        check(ent.fileType().isSymlink())
        check(!ent.fileType().isFile())
        check(!ent.fileType().isDir())
        check(ent.metadata().unwrap().fileType().isSymlink())
        check(!ent.metadata().unwrap().fileType().isFile())
        check(!ent.metadata().unwrap().fileType().isDir())
    }

    @kotlin.test.Test
    public fun symFileSelfLoopIoError() {
        val dir = Dir.tmp()
        dir.symlinkFile("a", "a")
        val wd = WalkDir.new(dir.path()).followLinks(true)
        val r = dir.runRecursive(wd)
        val (ents, errs) = Pair(r.sortedEnts(), r.errs())
        check(1 == ents.len())
        check(1 == errs.size)
        val err = errs[0]
        val expected = dir.join("a")
        check(expected == err.path())
        check(1 == err.depth())
        check(err.loopAncestor() == null)
        check(err.ioError() != null)
    }

    @kotlin.test.Test
    public fun symDirSelfLoopIoError() {
        val dir = Dir.tmp()
        dir.symlinkDir("a", "a")
        val wd = WalkDir.new(dir.path()).followLinks(true)
        val r = dir.runRecursive(wd)
        val (ents, errs) = Pair(r.sortedEnts(), r.errs())
        check(1 == ents.len())
        check(1 == errs.size)
        val err = errs[0]
        val expected = dir.join("a")
        check(expected == err.path())
        check(1 == err.depth())
        check(err.loopAncestor() == null)
        check(err.ioError() != null)
    }

    @kotlin.test.Test
    public fun minDepth1() {
        val dir = Dir.tmp()
        dir.mkdirp("a/b")
        val wd = WalkDir.new(dir.path()).minDepth(1)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.join("a"), dir.join("a").join("b")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun minDepth2() {
        val dir = Dir.tmp()
        dir.mkdirp("a/b")
        val wd = WalkDir.new(dir.path()).minDepth(2)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.join("a").join("b")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun maxDepth0() {
        val dir = Dir.tmp()
        dir.mkdirp("a/b")
        val wd = WalkDir.new(dir.path()).maxDepth(0)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf()))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun maxDepth1() {
        val dir = Dir.tmp()
        dir.mkdirp("a/b")
        val wd = WalkDir.new(dir.path()).maxDepth(1)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("a")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun maxDepth2() {
        val dir = Dir.tmp()
        dir.mkdirp("a/b")
        val wd = WalkDir.new(dir.path()).maxDepth(2)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("a"), dir.join("a").join("b")))
        check(expected == r.sortedPaths())
    }

    // Note: This test seems wrong. It should return nothing!
    @kotlin.test.Test
    public fun minMaxDepthDiffNada() {
        val dir = Dir.tmp()
        dir.mkdirp("a/b/c")
        val wd = WalkDir.new(dir.path()).minDepth(3).maxDepth(2)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.join("a").join("b").join("c")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun minMaxDepthDiff0() {
        val dir = Dir.tmp()
        dir.mkdirp("a/b/c")
        val wd = WalkDir.new(dir.path()).minDepth(2).maxDepth(2)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.join("a").join("b")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun minMaxDepthDiff1() {
        val dir = Dir.tmp()
        dir.mkdirp("a/b/c")
        val wd = WalkDir.new(dir.path()).minDepth(1).maxDepth(2)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.join("a"), dir.join("a").join("b")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun contentsFirst() {
        val dir = Dir.tmp()
        dir.touch("a")
        val wd = WalkDir.new(dir.path()).contentsFirst(true)
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.join("a"), dir.path().toPathBuf()))
        check(expected == r.paths())
    }

    @kotlin.test.Test
    public fun skipCurrentDir() {
        val dir = Dir.tmp()
        dir.mkdirp("foo/bar/baz")
        dir.mkdirp("quux")
        val paths = Vec.new()
        val it = WalkDir.new(dir.path()).intoIter()
        while (true) {
            val matchVal = it.next()
            if (matchVal == null) break
            val result = matchVal
            val ent = result.unwrap()
            paths.push(ent.path().toPathBuf())
            if (ent.fileName() == "bar") {
                it.skipCurrentDir()
            }
        }
        paths.sort()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("foo"), dir.join("foo").join("bar"), dir.join("quux")))
        check(expected == paths)
    }

    @kotlin.test.Test
    public fun filterEntry() {
        val dir = Dir.tmp()
        dir.mkdirp("foo/bar/baz/abc")
        dir.mkdirp("quux")
        val wd = WalkDir.new(dir.path()).intoIter().filterEntry({ ent -> ent.fileName() != "baz" })
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("foo"), dir.join("foo").join("bar"), dir.join("quux")))
        check(expected == r.sortedPaths())
    }

    @kotlin.test.Test
    public fun sortBy() {
        val dir = Dir.tmp()
        dir.mkdirp("foo/bar/baz/abc")
        dir.mkdirp("quux")
        val wd = WalkDir.new(dir.path()).sortBy({ a, b -> a.fileName().cmp(b.fileName()).reverse() })
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("quux"), dir.join("foo"), dir.join("foo").join("bar"), dir.join("foo").join("bar").join("baz"), dir.join("foo").join("bar").join("baz").join("abc")))
        check(expected == r.paths())
    }

    @kotlin.test.Test
    public fun sortByKey() {
        val dir = Dir.tmp()
        dir.mkdirp("foo/bar/baz/abc")
        dir.mkdirp("quux")
        val wd = WalkDir.new(dir.path()).sortByKey({ a -> a.fileName().toOwned() })
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("foo"), dir.join("foo").join("bar"), dir.join("foo").join("bar").join("baz"), dir.join("foo").join("bar").join("baz").join("abc"), dir.join("quux")))
        check(expected == r.paths())
    }

    @kotlin.test.Test
    public fun sortByFileName() {
        val dir = Dir.tmp()
        dir.mkdirp("foo/bar/baz/abc")
        dir.mkdirp("quux")
        val wd = WalkDir.new(dir.path()).sortByFileName()
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("foo"), dir.join("foo").join("bar"), dir.join("foo").join("bar").join("baz"), dir.join("foo").join("bar").join("baz").join("abc"), dir.join("quux")))
        check(expected == r.paths())
    }

    @kotlin.test.Test
    public fun sortMaxOpen() {
        val dir = Dir.tmp()
        dir.mkdirp("foo/bar/baz/abc")
        dir.mkdirp("quux")
        val wd = WalkDir.new(dir.path()).maxOpen(1).sortBy({ a, b -> a.fileName().cmp(b.fileName()).reverse() })
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("quux"), dir.join("foo"), dir.join("foo").join("bar"), dir.join("foo").join("bar").join("baz"), dir.join("foo").join("bar").join("baz").join("abc")))
        check(expected == r.paths())
    }

    @kotlin.test.Test
    public fun sameFileSystem() {
        // This test is a little weird since it's not clear whether it's a good
        // idea to setup a distinct mounted volume in these tests. Instead, we
        // probe for an existing one.
        if (!Path.new("/sys").isDir()) {
            return
        }
        val dir = Dir.tmp()
        dir.touch("a")
        dir.symlinkDir("/sys", "sys-link")
        // First, do a sanity check that things work without following symlinks.
        val wd = WalkDir.new(dir.path())
        val r = dir.runRecursive(wd)
        r.assertNoErrors()
        val expected = Vec.from(listOf(dir.path().toPathBuf(), dir.join("a"), dir.join("sys-link")))
        check(expected == r.sortedPaths())
        // ... now follow symlinks and ensure we don't descend into /sys.
        val wd1 = WalkDir.new(dir.path()).sameFileSystem(true).followLinks(true)
        val r1 = dir.runRecursive(wd1)
        r1.assertNoErrors()
        val expected1 = Vec.from(listOf(dir.path().toPathBuf(), dir.join("a"), dir.join("sys-link")))
        check(expected1 == r1.sortedPaths())
    }

    // Tests that skipCurrentDir doesn't destroy internal invariants.
    //
    // See: https://github.com/BurntSushi/walkdir/issues/118
    @kotlin.test.Test
    public fun regressionSkipCurrentDir() {
        val dir = Dir.tmp()
        dir.mkdirp("foo/a/b")
        dir.mkdirp("foo/1/2")
        val wd = WalkDir.new(dir.path()).maxOpen(1).intoIter()
        wd.next()
        wd.next()
        wd.next()
        wd.next()
        wd.skipCurrentDir()
        wd.skipCurrentDir()
        wd.next()
    }
}
