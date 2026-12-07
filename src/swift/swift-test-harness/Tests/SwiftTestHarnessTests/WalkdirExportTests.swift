import Testing
import Walkdir

@Suite("Walkdir Swift Export Suite")
struct WalkdirExportTests {
    @Test("WalkDir builder configures options and formats description")
    func walkDirBuilderOptions() {
        let walker = WalkDir.Companion.shared
            .new(root: "/tmp/example")
            .minDepth(depth: 1)
            .maxDepth(depth: 4)
            .followLinks(yes: true)
            .followRootLinks(yes: false)
            .contentsFirst(yes: true)
            .sameFileSystem(yes: true)
            .maxOpen(n: 0)
            .sortByFileName()
        let desc = walker.description
        #expect(desc.contains("root=/tmp/example"))
        #expect(desc.contains("minDepth=1"))
        #expect(desc.contains("maxDepth=4"))
        #expect(desc.contains("followLinks=true"))
        #expect(desc.contains("followRootLinks=false"))
        #expect(desc.contains("contentsFirst=true"))
        #expect(desc.contains("sameFileSystem=true"))
        #expect(desc.contains("maxOpen=1"))
    }

    @Test("FileType and IoErrorKind preserve flags and equality")
    func fileTypeAndErrorKinds() {
        let dir = FileType(isDir: true, isFile: false, isSymlink: false)
        let file = FileType(isDir: false, isFile: true, isSymlink: false)
        #expect(dir.isDir == true)
        #expect(dir.isFile == false)
        #expect(file.isFile == true)
        #expect(dir != file)
        #expect(IoErrorKind.NOT_FOUND != IoErrorKind.PERMISSION_DENIED)
    }
}
