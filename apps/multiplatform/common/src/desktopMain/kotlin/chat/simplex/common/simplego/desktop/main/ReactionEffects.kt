package chat.simplex.common.simplego.desktop.main

import chat.simplex.common.model.MREmojiChar
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** The eight reactions of the picker, in the design's order, with the core's emoji. */
enum class Reaction(val emoji: MREmojiChar) {
  UP(MREmojiChar.ThumbsUp),
  DOWN(MREmojiChar.ThumbsDown),
  SMILE(MREmojiChar.Smile),
  LAUGH(MREmojiChar.Laugh),
  SAD(MREmojiChar.Sad),
  HEART(MREmojiChar.Heart),
  LAUNCH(MREmojiChar.Launch),
  CHECK(MREmojiChar.Check);

  companion object {
    fun of(emoji: MREmojiChar): Reaction = entries.first { it.emoji == emoji }
  }
}

enum class ParticleKind { HEART, STAR, DROP, RING, ROCKET, CHIP }

/** The keyframes of the design: `sg-rise`, `sg-burst`, `sg-ring` and `sg-fly`. */
enum class ParticleAnim { RISE, BURST, RING, FLY }

/** An easing as a CSS cubic-bezier. */
data class Ease(val x1: Float, val y1: Float, val x2: Float, val y2: Float) {
  companion object {
    val DEFAULT = Ease(.2f, .8f, .2f, 1f)
    val LINEAR = Ease(0f, 0f, 1f, 1f)
  }
}

/**
 * One particle, as the design's `particles()` adds it: the box at [x], [y] (pane dp, top left) of
 * [w] x [h], the move [dx], [dy], the fall [g], the turn [r] (degrees), the scale [s], the colour
 * as ARGB, and the animation with its duration and delay in ms.
 */
data class Particle(
  val kind: ParticleKind,
  val x: Float, val y: Float, val w: Float, val h: Float,
  val dx: Float, val dy: Float, val g: Float, val r: Float, val s: Float,
  val anim: ParticleAnim, val durMs: Float, val delayMs: Float, val ease: Ease,
  val color: Long,
)

/**
 * SimpleGo: the reaction effects of the design file (`particles()`), number for number: the same
 * random sequence from the effect's sequence number, the same counts, sizes, paths and timings.
 * The design draws in an 800 dp high window; [paneHeight] moves the parts that start from the
 * bottom of the pane with it. [out]: the effect belongs to an own message (right side of the column).
 */
object ReactionEffects {
  const val CLEAR_MS = 3400L

  private val gold = listOf(0xFFD4AF37, 0xFFE2C25A, 0xFFF7E7A6, 0xFFBE9A2C)

  fun particles(reaction: Reaction, seq: Int, out: Boolean, paneWidth: Float, columnWidth: Float, paneHeight: Float = 800f): List<Particle> {
    var seed = seq.toLong() * 9301 + 49297
    fun rnd(): Double {
      seed = (seed * 9301 + 49297) % 233280
      return seed / 233280.0
    }
    fun rr(a: Double, b: Double): Float = (a + (b - a) * rnd()).toFloat()
    fun pick(list: List<Long>): Long = list[floor(rnd() * list.size).toInt()]
    val bottom = paneHeight - 800f
    val colL = (paneWidth - columnWidth) / 2
    val ox = if (out) colL + columnWidth - 110 else colL + 110
    val oy = 560f + bottom
    val res = ArrayList<Particle>()
    fun add(
      kind: ParticleKind, x: Float, y: Float, w: Float, h: Float = w, dx: Float = 0f, dy: Float = 0f, g: Float = 0f, r: Float = 0f, s: Float = 1f,
      anim: ParticleAnim, dur: Float, delay: Float = 0f, ease: Ease = Ease.DEFAULT, color: Long = 0xFFD4AF37,
    ) {
      res.add(Particle(kind, x, y, w, h, dx, dy, g, r, s, anim, dur, delay, ease, color))
    }
    when (reaction) {
      Reaction.HEART -> repeat(30) {
        val w = rr(14.0, 34.0)
        add(ParticleKind.HEART, x = rr(colL.toDouble(), (colL + columnWidth - w).toDouble()), y = 810f + bottom, w = w, dx = rr(-40.0, 40.0), dy = -rr(700.0, 950.0),
          anim = ParticleAnim.RISE, dur = rr(1800.0, 2800.0), delay = rr(0.0, 800.0), ease = Ease(.3f, .6f, .4f, 1f), color = pick(gold))
      }
      Reaction.UP -> repeat(16) {
        val a = rr(0.0, PI * 2)
        val d = rr(60.0, 150.0)
        val w = rr(10.0, 18.0)
        add(ParticleKind.STAR, x = ox - w / 2, y = oy - w / 2, w = w, dx = cos(a) * d, dy = sin(a) * d - 40, g = 30f, r = 90f, s = rr(.8, 1.4),
          anim = ParticleAnim.BURST, dur = rr(900.0, 1300.0), color = pick(gold))
      }
      Reaction.LAUGH -> repeat(56) {
        val w = rr(6.0, 10.0)
        val h = rr(10.0, 14.0)
        val dx = rr(-220.0, 220.0)
        val dy = -rr(140.0, 380.0)
        val r = rr(180.0, 540.0) * (if (rnd() < .5) -1 else 1)
        add(ParticleKind.CHIP, x = ox - w / 2, y = oy, w = w, h = h, dx = dx, dy = dy, g = 380f, r = r, s = 1f,
          anim = ParticleAnim.BURST, dur = rr(1600.0, 2400.0), ease = Ease(.15f, .7f, .3f, 1f), color = pick(gold + listOf(0xFFF2F2F2, 0xFF9C9CA3)))
      }
      Reaction.SMILE -> {
        add(ParticleKind.RING, x = ox, y = oy, w = 70f, s = 6f, anim = ParticleAnim.RING, dur = 1300f, ease = Ease(.2f, .7f, .3f, 1f), color = 0x8CD4AF37)
        repeat(10) {
          val a = rr(0.0, PI * 2)
          val d = rr(40.0, 110.0)
          val w = rr(8.0, 14.0)
          add(ParticleKind.STAR, x = ox - w / 2, y = oy - w / 2, w = w, dx = cos(a) * d, dy = sin(a) * d - 30, g = 20f, r = 60f, s = 1f,
            anim = ParticleAnim.BURST, dur = rr(1000.0, 1400.0), delay = rr(80.0, 260.0), color = pick(gold))
        }
      }
      Reaction.SAD -> repeat(24) {
        val w = rr(8.0, 14.0)
        add(ParticleKind.DROP, x = rr(colL.toDouble(), (colL + columnWidth).toDouble()), y = -40f, w = w, dx = rr(0.0, 10.0), dy = rr(860.0, 940.0) + bottom, s = rr(.7, 1.2),
          anim = ParticleAnim.RISE, dur = rr(1600.0, 2400.0), delay = rr(0.0, 900.0), ease = Ease.LINEAR, color = pick(listOf(0xFF9C9CA3, 0xFFB4B4BA, 0xFF5C5C62)))
      }
      Reaction.DOWN -> repeat(10) {
        val w = rr(6.0, 10.0)
        add(ParticleKind.DROP, x = ox - w / 2, y = oy, w = w, dx = rr(-60.0, 60.0), dy = rr(20.0, 80.0), g = 40f, r = 0f, s = 1f,
          anim = ParticleAnim.BURST, dur = rr(700.0, 1000.0), color = pick(listOf(0xFF5C5C62, 0xFF9C9CA3)))
      }
      Reaction.LAUNCH -> {
        add(ParticleKind.ROCKET, x = colL, y = 760f + bottom, w = 56f, anim = ParticleAnim.FLY, dur = 1500f, ease = Ease(.5f, 0f, .3f, 1f))
        repeat(16) { i ->
          val f = i / 16f
          val w = rr(8.0, 14.0)
          add(ParticleKind.STAR, x = colL + 24 + f * 500, y = 780 - f * 700 + bottom, w = w, dx = rr(-20.0, 20.0), dy = rr(10.0, 40.0), g = 30f, r = 90f, s = 1f,
            anim = ParticleAnim.BURST, dur = 700f, delay = 300 + f * 1000, color = pick(gold))
        }
      }
      Reaction.CHECK -> repeat(3) { i ->
        add(ParticleKind.RING, x = ox, y = oy, w = 60f, s = 3f + i, anim = ParticleAnim.RING, dur = 1100f, delay = i * 160f, ease = Ease(.2f, .7f, .3f, 1f), color = 0xFFD4AF37)
      }
    }
    return res
  }

  /** How many particles each reaction plays. */
  fun count(reaction: Reaction): Int = particles(reaction, 1, out = true, paneWidth = 920f, columnWidth = 760f).size
}

/** The state of one particle at a time [t] ms after the effect started. */
data class ParticleFrame(val tx: Float, val ty: Float, val rotation: Float, val scale: Float, val alpha: Float)

object ParticleMotion {
  /** null before the particle's delay; after its end it stays at its last frame (alpha 0 for every animation but the rocket). */
  fun frame(p: Particle, t: Float): ParticleFrame? {
    if (t < p.delayMs) return null
    val raw = ((t - p.delayMs) / p.durMs).coerceIn(0f, 1f)
    return when (p.anim) {
      ParticleAnim.RISE -> {
        // transform only at 0 % and 100 %, opacity at 0, 12 and 100 %
        val e = ease(p.ease, raw)
        val alpha = if (raw < 0.12f) ease(p.ease, raw / 0.12f) else 1f - ease(p.ease, (raw - 0.12f) / 0.88f)
        ParticleFrame(p.dx * e, p.dy * e, 0f, p.s, alpha)
      }
      ParticleAnim.BURST -> {
        if (raw < 0.55f) {
          val e = ease(p.ease, raw / 0.55f)
          ParticleFrame(p.dx * e, p.dy * e, p.r * e, 0.5f + (p.s - 0.5f) * e, 1f)
        } else {
          val e = ease(p.ease, (raw - 0.55f) / 0.45f)
          ParticleFrame(p.dx, p.dy + p.g * e, p.r + p.r * e, p.s, 1f - e)
        }
      }
      ParticleAnim.RING -> {
        val e = ease(p.ease, raw)
        ParticleFrame(0f, 0f, 0f, 0.2f + (p.s - 0.2f) * e, 0.9f * (1f - e))
      }
      ParticleAnim.FLY -> {
        val e = ease(p.ease, raw)
        val alpha = if (raw < 0.1f) ease(p.ease, raw / 0.1f) else 1f
        ParticleFrame(520f * e, -760f * e, 35f, 1f, alpha)
      }
    }
  }

  /** The end of the last particle, in ms. */
  fun duration(particles: List<Particle>): Float = particles.maxOfOrNull { it.delayMs + it.durMs } ?: 0f

  /** A CSS cubic-bezier at [x], solved for its parameter by bisection. */
  fun ease(e: Ease, x: Float): Float {
    if (x <= 0f) return 0f
    if (x >= 1f) return 1f
    if (e == Ease.LINEAR) return x
    fun bez(a: Float, b: Float, t: Float): Float {
      val u = 1 - t
      return 3 * u * u * t * a + 3 * u * t * t * b + t * t * t
    }
    var lo = 0f
    var hi = 1f
    var t = x
    repeat(30) {
      t = (lo + hi) / 2
      if (bez(e.x1, e.x2, t) < x) lo = t else hi = t
    }
    return bez(e.y1, e.y2, t)
  }
}
