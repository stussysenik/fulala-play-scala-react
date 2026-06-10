package fulax.auth

import java.security.SecureRandom
import java.time.Instant

import at.favre.lib.crypto.bcrypt.BCrypt
import fulax.db.Tx
import play.api.libs.json._

/**
 * Admin authentication — the port of the source repos' adminUsers /
 * adminSessions: bcrypt password hashes, opaque random session tokens,
 * string roles. Pure logic over a Tx, so it composes into Fulax mutations
 * and stays trivially testable.
 *
 * Deliberately boring crypto: bcrypt cost 12, 256-bit tokens from
 * SecureRandom, server-side expiry. No JWTs — sessions we can revoke.
 */
object AuthService {

  val SessionTtlMillis: Long = 30L * 24 * 60 * 60 * 1000 // 30 days

  private val random = new SecureRandom()

  def createAdmin(tx: Tx, email: String, password: String, name: String, role: String): JsObject = {
    require(password.length >= 8, "Password must be at least 8 characters")
    val hash = BCrypt.withDefaults().hashToString(12, password.toCharArray)
    val user = tx.insert(
      "admin_users",
      Json.obj("email" -> email.trim.toLowerCase, "userName" -> name, "role" -> role, "passwordHash" -> hash)
    )
    publicUser(user)
  }

  /** Returns (sessionToken, publicUser) on success; None on bad credentials. */
  def login(tx: Tx, email: String, password: String, now: Instant = Instant.now()): Option[(String, JsObject)] =
    tx.query("admin_users").whereEq("email", JsString(email.trim.toLowerCase)).first().flatMap { user =>
      val hash = (user \ "passwordHash").as[String]
      if (BCrypt.verifyer().verify(password.toCharArray, hash).verified) {
        val token = newToken()
        tx.insert(
          "admin_sessions",
          Json.obj(
            "token"     -> token,
            "userId"    -> (user \ "id").as[String],
            "expiresAt" -> (now.toEpochMilli + SessionTtlMillis)
          )
        )
        Some((token, publicUser(user)))
      } else None
    }

  /** Resolves a session token to an Identity — None if unknown or expired. */
  def validate(tx: Tx, token: String, now: Instant = Instant.now()): Option[Identity.Admin] =
    for {
      session <- tx.query("admin_sessions").whereEq("token", JsString(token)).first()
      if (session \ "expiresAt").as[Long] > now.toEpochMilli
      user <- tx.get("admin_users", (session \ "userId").as[String])
    } yield Identity.Admin(
      userId = (user \ "id").as[String],
      email = (user \ "email").as[String],
      role = (user \ "role").as[String]
    )

  /** Revokes a session. True if a session was actually deleted. */
  def logout(tx: Tx, token: String): Boolean =
    tx.query("admin_sessions").whereEq("token", JsString(token)).first() match {
      case Some(session) => tx.delete("admin_sessions", (session \ "id").as[String])
      case None          => false
    }

  /** Strips the password hash — the shape that may leave the server. */
  private def publicUser(user: JsObject): JsObject = user - "passwordHash"

  private def newToken(): String = {
    val bytes = new Array[Byte](32)
    random.nextBytes(bytes)
    bytes.map("%02x".format(_)).mkString
  }
}
