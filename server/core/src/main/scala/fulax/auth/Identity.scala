package fulax.auth

/**
 * Who is calling a Fulax function.
 *
 * Admin staff authenticate with email + password and get a role; anonymous
 * table-ordering customers are identified only by their table session — both
 * arrive at functions through the same type so authorization logic stays in
 * one place.
 */
sealed trait Identity

object Identity {
  /** A logged-in admin user (adminUsers table). */
  final case class Admin(userId: String, email: String, role: String) extends Identity

  /** An anonymous customer bound to a table-ordering session (QR scan). */
  final case class Anonymous(sessionId: String) extends Identity
}
