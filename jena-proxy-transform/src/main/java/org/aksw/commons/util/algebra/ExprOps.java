package org.aksw.commons.util.algebra;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;




public interface ExprOps<E, V> {
    /** Return an expression's immediate sub expressions */
    List<E> getSubExprs(E expr);

    /** Create a copy of an expression that serves as a prototype with the given sub expressions */
    E copy(E proto, List<E> subEs);

    /** Return true iff the argument is a function expression */
    boolean isFunction(E expr);

    /** Get the expression as a variable - null if it is not a variable */
    V asVar(E expr);

    /** Create an expression that represents the given variable */
    E varToExpr(V var);

    /** Return a string representation of an expression */
    String toString(E expr);

    default boolean isVar(E expr) {
        return asVar(expr) != null;
    }

    /**
     * Returns all variables mentioned in an expression.
     * This method is provided for convenience.
     *
     * @implNote Relies on {@link ExprOps#varsMentioned(ExprOps, Object)}}
     */
    default Set<V> varsMentioned(E expr) {
        return ExprOps.varsMentioned(this, expr);
    }

    /** Computes the used variables. Prefer {@link ExprOps#varsMentioned(Object)} for applications. */
    public static <E, V> Set<V> varsMentioned(ExprOps<E, V> exprOps, E expr) {
        Set<V> result = postOrder(expr, exprOps::getSubExprs).stream()
            .map(e -> exprOps.isVar(e) ? exprOps.asVar(e) : null)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        return result;
    }

    /** Gets the leaf expressions of the given expression - i.e. those expressions that themselves do not have any sub expressions. */
    public static <E, V> Set<E> getLeafs(ExprOps<E, V> exprOps, E expr) {
        Set<E> result = postOrder(expr, exprOps::getSubExprs).stream()
            .filter(e -> exprOps.getSubExprs(e).isEmpty())
            .collect(Collectors.toCollection(LinkedHashSet::new));
        return result;
    }

    public static <E, V> E replace(ExprOps<E, V> exprOps, E expr, Function<? super E, ? extends E> fn) {
        List<E> subExprsBefore = exprOps.getSubExprs(expr);
        List<E> subExprsAfter = new ArrayList<>(subExprsBefore.size());
        boolean change = false;
        for (E subExprBefore : subExprsBefore) {
            E subExprAfter = replace(exprOps, subExprBefore, fn);
            subExprsAfter.add(subExprAfter);
            if (subExprAfter != subExprBefore) {
                change = true;
            }
        }
        E arg = change
                ? exprOps.copy(expr, subExprsAfter)
                : expr;
        E result = fn.apply(arg);
        return result;
    }

    /** Pre order is probably not that useful */
    public static <E, V> E replaceTopDown(ExprOps<E, V> exprOps, E expr, Function<? super E, ? extends E> fn) {
        E result = fn.apply(expr);
        if (result == expr) { // No change yet
            List<E> subExprsBefore = exprOps.getSubExprs(expr);
            List<E> subExprsAfter = new ArrayList<>();
            boolean change = false;
            for (E subExprBefore : subExprsBefore) {
                E subExprAfter = replaceTopDown(exprOps, subExprBefore, fn);
                if (subExprAfter != subExprBefore) {
                    change = true;
                }
                subExprsAfter.add(subExprAfter);
            }

            if (change) {
                result = exprOps.copy(expr, subExprsAfter);
            }
        }
        return result;
    }

    // public static <V, C extends Collection<V>> toVars()
//
//    default boolean isConstant(E expr) {
//        boolean result = !isFunction(expr) && !isVar(expr);
//        return result;
//    }

    /** Depth-first post-order traversal of a tree (replacement for guava's graph Traverser). */
    static <E> java.util.List<E> postOrder(E root, java.util.function.Function<? super E, ? extends java.lang.Iterable<? extends E>> childrenFn) {
        java.util.List<E> result = new java.util.ArrayList<>();
        collectPostOrder(root, childrenFn, result);
        return result;
    }

    private static <E> void collectPostOrder(E node, java.util.function.Function<? super E, ? extends java.lang.Iterable<? extends E>> childrenFn, java.util.List<E> sink) {
        for (E child : childrenFn.apply(node)) {
            collectPostOrder(child, childrenFn, sink);
        }
        sink.add(node);
    }
}
