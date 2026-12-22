package org.aksw.jena.proxy.transform.support;

import java.util.Objects;
import java.util.function.LongUnaryOperator;

/**
 * Minimal half-open-or-closed long interval, replacing the guava {@code Range<Long>}
 * usage of the copied upstream code. Only the semantics actually exercised by this
 * module are implemented: a always-present closed lower bound and an optional upper
 * bound that is open or closed. Ranges built here are inherently canonical over
 * {@code DiscreteDomain.longs()}.
 */
public class LongRange {

	/** Marker for the (absent) infinite upper bound. */
	public static final long NO_UPPER_BOUND = Long.MAX_VALUE;

	private final long lower; // always closed
	private final boolean hasUpper;
	private final long upper; // meaningful iff hasUpper
	private final boolean upperClosed;

	private LongRange(long lower, boolean hasUpper, long upper, boolean upperClosed) {
		this.lower = lower;
		this.hasUpper = hasUpper;
		this.upper = upper;
		this.upperClosed = upperClosed;
	}

	public static LongRange atLeast(long lower) {
		return new LongRange(lower, false, 0, false);
	}

	public static LongRange closedOpen(long lower, long upper) {
		if (upper <= lower) {
			throw new IllegalArgumentException("Empty range: [" + lower + ", " + upper + ")");
		}
		return new LongRange(lower, true, upper, false);
	}

	public static LongRange closed(long lower, long upper) {
		if (upper < lower) {
			throw new IllegalArgumentException("Empty range: [" + lower + ", " + upper + "]");
		}
		return new LongRange(lower, true, upper, true);
	}

	public boolean hasUpperBound() {
		return hasUpper;
	}

	public long lowerEndpoint() {
		return lower;
	}

	public long upperEndpoint() {
		if (!hasUpper) {
			throw new IllegalStateException("Range has no upper bound: " + this);
		}
		return upper;
	}

	public boolean isUpperClosed() {
		return upperClosed;
	}

	/** Canonical form over longs — these ranges are always canonical, so this is identity. */
	public LongRange canonical() {
		return this;
	}

	/** Map both finite endpoints (guava {@code Range.map} analogue for the shapes used here). */
	public LongRange map(LongUnaryOperator f) {
		long newLower = f.applyAsLong(lower);
		if (!hasUpper) {
			return new LongRange(newLower, false, 0, false);
		}
		long newUpper = f.applyAsLong(upper);
		return new LongRange(newLower, true, newUpper, upperClosed);
	}

	/** Interval intersection; returns {@code null} when the ranges do not overlap. */
	public LongRange intersection(LongRange other) {
		if (other == null) {
			return null;
		}
		long lo = Math.max(this.lower, other.lower); // both lower bounds are closed in all shapes built here

		boolean hasUpper;
		long hi = 0;
		boolean hiClosed = false;
		if (this.hasUpper && other.hasUpper) {
			hasUpper = true;
			hi = Math.min(this.upperEndpoint(), other.upperEndpoint());
			hiClosed = this.isUpperClosed() && other.isUpperClosed();
		} else if (this.hasUpper) {
			hasUpper = true;
			hi = this.upperEndpoint();
			hiClosed = this.isUpperClosed();
		} else if (other.hasUpper) {
			hasUpper = true;
			hi = other.upperEndpoint();
			hiClosed = other.isUpperClosed();
		} else {
			hasUpper = false;
		}

		if (hasUpper && (hi < lo || (hi == lo && !hiClosed))) {
			return null; // no overlap
		}
		return hasUpper ? (hiClosed ? closed(lo, hi) : closedOpen(lo, hi)) : atLeast(lo);
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		if (!(o instanceof LongRange)) {
			return false;
		}
		LongRange that = (LongRange) o;
		return lower == that.lower && hasUpper == that.hasUpper && upper == that.upper
				&& upperClosed == that.upperClosed;
	}

	@Override
	public int hashCode() {
		return Objects.hash(lower, hasUpper, upper, upperClosed);
	}

	@Override
	public String toString() {
		return hasUpper ? "[" + lower + ", " + (upperClosed ? "]" : ")") + " " + upper
				: "[" + lower + ", +inf)";
	}
}
