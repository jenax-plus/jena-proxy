package org.aksw.jena.proxy.transform.udf;

import java.util.Set;

import org.aksw.jenax.model.shacl.domain.ShPrefixDeclaration;
import org.aksw.jenax.model.shacl.domain.ShPrefixMapping;
import org.aksw.jenax.model.shacl.domain.ShTerms;
import org.apache.jena.enhanced.EnhGraph;
import org.apache.jena.graph.Node;
import org.apache.jena.rdf.model.Property;

/** Hand-written view for {@link ShPrefixMapping} (replaces reprogen proxy). */
public class ShPrefixMappingImpl extends AbstractResourceView implements ShPrefixMapping {

	public ShPrefixMappingImpl(Node node, EnhGraph eg) {
		super(node, eg);
	}

	private Property pOwlImports() {
		return prop("owl#import");
	}

	private Property pPrefixDeclarations() {
		return prop(ShTerms.declare);
	}

	@Override
	public Set<ShPrefixMapping> getOwlImports() {
		return getResourceSet(pOwlImports(), ShPrefixMapping.class);
	}

	@Override
	public Set<ShPrefixDeclaration> getPrefixDeclarations() {
		return getResourceSet(pPrefixDeclarations(), ShPrefixDeclaration.class);
	}
}
