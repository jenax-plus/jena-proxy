package org.aksw.jena.proxy.transform.udf;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

import org.aksw.jena_sparql_api.common.DefaultPrefixes;
import org.apache.jena.enhanced.EnhGraph;
import org.apache.jena.graph.Node;
import org.apache.jena.rdf.model.Literal;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.StmtIterator;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.rdf.model.impl.ResourceImpl;

/**
 * Base class for hand-written resource view implementations.
 *
 * <p>Replaces the runtime code generation that upstream jenax performed via
 * jenax-reprogen (byte-buddy based) for {@code @ResourceView} interfaces.
 * Each getter maps to a single RDF property as declared by the interface's
 * {@code @Iri} annotations; see {@link UdfViewsInit} for the enhancer
 * registration that makes {@code resource.as(X.class)} produce these views.</p>
 */
public abstract class AbstractResourceView extends ResourceImpl {

	protected AbstractResourceView(Node node, EnhGraph eg) {
		super(node, eg);
	}

	/** Resolve a possibly compact ({@code prefix:local}) IRI against the model's prefixes. */
	protected String resolveIri(String iriOrCompact) {
		if (iriOrCompact.indexOf(':') < 0 || iriOrCompact.startsWith("http://") || iriOrCompact.startsWith("https://")) {
			return iriOrCompact;
		}
		int i = iriOrCompact.indexOf(':');
		String prefix = iriOrCompact.substring(0, i);
		String local = iriOrCompact.substring(i + 1);
		Model model = getModel();
		String ns = model.getNsPrefixURI(prefix);
		if (ns == null) {
			ns = DefaultPrefixes.get().getNsPrefixURI(prefix);
		}
		if (ns == null) {
			throw new IllegalArgumentException("Cannot resolve prefix '" + prefix + "' of IRI '" + iriOrCompact + "'");
		}
		return ns + local;
	}

	protected Property prop(String iriOrCompact) {
		return getModel().createProperty(resolveIri(iriOrCompact));
	}

	/**
	 * All object values of a property. RDF list nodes (rdf:first / rdf:rest chains)
	 * are expanded to their items, matching the semantics the upstream reprogen-based
	 * views provided for List/Set-typed getters.
	 */
	protected List<RDFNode> values(Property p) {
		List<RDFNode> result = new ArrayList<>();
		StmtIterator it = listProperties(p);
		while (it.hasNext()) {
			collectValues(it.next().getObject(), result);
		}
		it.close();
		return result;
	}

	private void collectValues(RDFNode node, List<RDFNode> sink) {
		if (node.isResource() && isRdfListNode(node.asResource())) {
			Resource list = node.asResource();
			while (list.hasProperty(RDF.first)) {
				sink.add(list.getRequiredProperty(RDF.first).getObject());
				StmtIterator restIt = list.listProperties(RDF.rest);
				if (!restIt.hasNext()) {
					break; // malformed list: no rest, stop
				}
				RDFNode rest = restIt.next().getObject();
				if (rest.isResource() && isNil(rest.asResource())) {
					return;
				}
				if (!rest.isResource()) {
					sink.add(rest);
					return;
				}
				list = rest.asResource();
			}
			return;
		}
		sink.add(node);
	}

	private boolean isRdfListNode(Resource r) {
		return r.hasProperty(RDF.first) || r.hasProperty(RDF.rest);
	}

	private boolean isNil(Resource r) {
		return r.getURI() != null && r.getURI().equals(RDF.nil.getURI());
	}

	/** First value of a single-valued string property, or {@literal null}. */
	protected String getSingleString(Property p) {
		List<RDFNode> values = values(p);
		if (values.isEmpty()) {
			return null;
		}
		return objectToString(values.get(0));
	}

	/** All values of a string property, in document order. */
	protected List<String> getStringList(Property p) {
		List<String> result = new ArrayList<>();
		for (RDFNode node : values(p)) {
			result.add(objectToString(node));
		}
		return result;
	}

	/** All object resources of a property, converted to the given view type. */
	protected <T extends Resource> Set<T> getResourceSet(Property p, Class<T> viewType) {
		Set<T> result = new LinkedHashSet<>();
		for (RDFNode node : values(p)) {
			if (node.isResource()) {
				result.add(node.asResource().as(viewType));
			}
		}
		return result;
	}

	/** Optional single object resource converted to the given view type, or {@literal null}. */
	protected <T extends Resource> T getSingleResource(Property p, Class<T> viewType) {
		List<RDFNode> values = values(p);
		if (values.isEmpty()) {
			return null;
		}
		RDFNode node = values.get(0);
		if (!node.isResource()) {
			return null;
		}
		return node.asResource().as(viewType);
	}

	/** Optional single boolean literal as {@link Boolean} ({@literal null} when absent). */
	protected Boolean getOptionalBoolean(Property p) {
		for (RDFNode node : values(p)) {
			if (node.isLiteral()) {
				return node.as(Literal.class).getBoolean();
			}
		}
		return null;
	}

	@SuppressWarnings("unchecked")
	protected <T extends Resource> T setSingleResource(Property p, RDFNode value) {
		setSingle(p, value);
		return (T) this;
	}

	protected void setStringProperty(Property p, String value) {
		setSingle(p, getModel().createLiteral(value));
	}

	/** Replace all values of a single-valued property with one node. */
	protected void setSingle(Property p, RDFNode value) {
		Model model = getModel();
		StmtIterator it = listProperties(p);
		while (it.hasNext()) {
			model.remove(it.next());
		}
		it.close();
		model.add(model.createStatement(this, p, value));
	}

	private String objectToString(RDFNode node) {
		return node.isLiteral() ? node.as(Literal.class).getString() : node.asResource().getURI();
	}
}
