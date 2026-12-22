package org.aksw.jena.proxy.transform.udf;

import org.aksw.jenax.model.shacl.domain.ShPrefixDeclaration;
import org.aksw.jenax.model.shacl.domain.ShTerms;
import org.apache.jena.enhanced.EnhGraph;
import org.apache.jena.graph.Node;
import org.apache.jena.rdf.model.Property;

/** Hand-written view for {@link ShPrefixDeclaration} (replaces reprogen proxy). */
public class ShPrefixDeclarationImpl extends AbstractResourceView implements ShPrefixDeclaration {

	public ShPrefixDeclarationImpl(Node node, EnhGraph eg) {
		super(node, eg);
	}

	private Property pName() {
		return prop("rdfs:label");
	}

	private Property pPrefix() {
		return prop(ShTerms.prefix);
	}

	private Property pNamespace() {
		return prop(ShTerms.namespace);
	}

	@Override
	public String getName() {
		return getSingleString(pName());
	}

	@Override
	public String getPrefix() {
		return getSingleString(pPrefix());
	}

	@Override
	public ShPrefixDeclaration setPrefix(String prefix) {
		setStringProperty(pPrefix(), prefix);
		return this;
	}

	@Override
	public String getIri() {
		return getSingleString(pNamespace());
	}

	@Override
	public ShPrefixDeclaration setIri(String namespace) {
		setStringProperty(pNamespace(), namespace);
		return this;
	}
}
