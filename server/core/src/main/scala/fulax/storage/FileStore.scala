package fulax.storage

import java.nio.file.{Files, Path}

/**
 * File storage port. Backs menu photos, gallery and media.
 *
 * Local disk in dev (this file); an S3-compatible adapter slots in later
 * without touching any caller — the port is the contract, not the disk.
 */
trait FileStore {
  /** Stores bytes under a key; overwrites silently (keys are content-addressed by callers). */
  def put(key: String, bytes: Array[Byte]): StoredFile
  def get(key: String): Option[Array[Byte]]
  def delete(key: String): Boolean
  /** Public URL the web apps can load the file from. */
  def url(key: String): String
}

final case class StoredFile(key: String, size: Long)

/**
 * Dev implementation: files under a root directory. Keys may contain `/`
 * for namespacing (`menu/dumplings.webp`) but never escape the root —
 * traversal is rejected, not sanitised, so bugs surface loudly.
 */
final class LocalFileStore(root: Path) extends FileStore {
  Files.createDirectories(root)

  def put(key: String, bytes: Array[Byte]): StoredFile = {
    val target = resolve(key)
    Files.createDirectories(target.getParent)
    Files.write(target, bytes)
    StoredFile(key, bytes.length.toLong)
  }

  def get(key: String): Option[Array[Byte]] = {
    val target = resolve(key)
    if (Files.isRegularFile(target)) Some(Files.readAllBytes(target)) else None
  }

  def delete(key: String): Boolean = Files.deleteIfExists(resolve(key))

  def url(key: String): String = s"/files/$key"

  private def resolve(key: String): Path = {
    require(key.nonEmpty, "Empty file key")
    val target = root.resolve(key).normalize()
    require(target.startsWith(root), s"File key escapes the store root: $key")
    target
  }
}
