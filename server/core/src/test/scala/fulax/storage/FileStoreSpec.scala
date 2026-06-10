package fulax.storage

import java.nio.file.Files

import org.scalatest.funspec.AnyFunSpec
import org.scalatest.matchers.should.Matchers

class FileStoreSpec extends AnyFunSpec with Matchers {

  private def freshStore() = new LocalFileStore(Files.createTempDirectory("fulax-files"))

  describe("LocalFileStore") {
    it("round-trips bytes, including namespaced keys") {
      val store = freshStore()
      val bytes = "dumpling photo bytes".getBytes("UTF-8")

      store.put("menu/dumplings.webp", bytes) shouldBe StoredFile("menu/dumplings.webp", bytes.length.toLong)
      store.get("menu/dumplings.webp").map(new String(_, "UTF-8")) shouldBe Some("dumpling photo bytes")
      store.url("menu/dumplings.webp") shouldBe "/files/menu/dumplings.webp"
    }

    it("returns None for missing keys and false when deleting them") {
      val store = freshStore()
      store.get("nope.png") shouldBe empty
      store.delete("nope.png") shouldBe false
    }

    it("deletes stored files") {
      val store = freshStore()
      store.put("a.txt", Array[Byte](1, 2, 3))
      store.delete("a.txt") shouldBe true
      store.get("a.txt") shouldBe empty
    }

    it("rejects path traversal instead of sanitising it") {
      val store = freshStore()
      an[IllegalArgumentException] should be thrownBy store.put("../escape.txt", Array[Byte](1))
      an[IllegalArgumentException] should be thrownBy store.get("menu/../../etc/passwd")
      an[IllegalArgumentException] should be thrownBy store.put("", Array[Byte](1))
    }
  }
}
