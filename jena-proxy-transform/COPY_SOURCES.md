# Self-contained sources

These classes were copied from upstream projects so this module depends only on Jena and jena-proxy itself.
Do not edit package names casually; they mirror the upstream FQNs used by the surrounding code.

| File | Origin |
|---|---|
| `org/aksw/commons/collections/CartesianProduct.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/CartesianProductIterator.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/CollectionUtils.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/IterableUtils.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/IteratorIterable.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/IteratorUtils.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/MapUtils.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/PrefetchIterator.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/SetUtils.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/SinglePrefetchIterator.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/diff/Diff.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/diff/IDiff.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/generator/Generator.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/generator/GeneratorFilter.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/generator/GeneratorForwarding.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/generator/GeneratorFromFunction.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/collections/generator/GeneratorTransforming.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/tuple/accessor/TupleAccessor.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/tuple/bridge/TupleBridge.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/tuple/bridge/TupleBridge3.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/tuple/bridge/TupleBridge4.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/algebra/ExprFilter.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/algebra/ExprOps.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/algebra/GenericFactorizer.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/closeable/AutoCloseableBase.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/closeable/AutoCloseableWithLeakDetectionBase.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/closeable/AutoCloseableWrapperBase.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/exception/ExceptionUtilsAksw.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/exception/FinallyRunAll.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/function/FixpointIteration.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/function/ThrowingRunnable.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/healthcheck/HealthcheckRunner.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/obj/HasSelf.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/obj/ObjectUtils.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/stack_trace/StackTraceUtils.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/commons/util/string/StringUtils.java` | aksw-commons (sources jar 0.9.13) |
| `org/aksw/jena_sparql_api/common/DefaultPrefixes.java` | jenax-resources-parent/jenax-resources-prefixes |
| `org/aksw/jenax/annotation/reprogen/Iri.java` | jenax-annotations-parent/jenax-annotations-reprogen |
| `org/aksw/jenax/annotation/reprogen/Iris.java` | jenax-annotations-parent/jenax-annotations-reprogen |
| `org/aksw/jenax/annotation/reprogen/ResourceView.java` | jenax-annotations-parent/jenax-annotations-reprogen |
| `org/aksw/jenax/arq/util/binding/BindingMapper.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/binding/BindingMapperQuad.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/binding/BindingMapperTriple.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/binding/BindingOverMapMutable.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/binding/BindingUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/binding/MapFromBinding.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/binding/QueryIterOverQueryExec.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/binding/QueryIterOverQueryIteratorSupplier.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/binding/QueryIteratorCount.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/dataset/DatasetDescriptionUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/dataset/DynamicDatasetUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/exception/HttpExceptionUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/exec/query/PaginationQueryIterator.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/exec/query/QueryExecAdapter.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/exec/query/QueryExecTransform.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/exec/query/QueryExecUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/exec/query/QueryExecutionUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/exec/query/QueryPaginator.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/exec/update/UpdateExecTransform.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/expr/ClauseUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/expr/CnfUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/expr/ExprListUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/expr/ExprUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/expr/FilterUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/io/NTripleUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/irixresolver/IRIxResolverUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/node/NodeEnvsubst.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/node/NodeTransformCollectNodes.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/node/NodeTransformLib2.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/node/NodeTransformRenameMap.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/node/NodeTransformSignaturize.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/node/NodeUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/node/VarScopeUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/op/OpTransform.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/op/OpTransformFromExprTransform.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/op/OpTransformList.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/op/OpTransforms.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/prefix/PrefixMappingTrie.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/prefix/PrefixUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/prologue/PrologueUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/quad/QuadPatternUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/quad/QuadUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/quad/SetFromDatasetGraph.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/query/OpTransformBuilder.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/query/OpVisitorTriplesQuads.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/query/QueryExecTransformBuilder.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/query/QueryExecTransformList.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/query/QueryTransform.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/query/QueryTransformBuilder.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/query/QueryTransformFromOpTransform.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/query/QueryTransformList.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/query/TransformCollectOps.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/query/TransformCopyAdapter.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/query/TransformList.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/syntax/ElementTransformSubst2.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/syntax/ElementUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/syntax/ElementVisitorBaseChecked.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/syntax/ElementVisitorDatasetGraph.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/syntax/ElementVisitorGetSubElements.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/syntax/ElementVisitorGraph.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/syntax/QueryGenerationUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/syntax/QueryUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/syntax/VarExprListUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/triple/SetFromGraph.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/triple/TripleUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/tuple/QuadAccessor.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/tuple/TupleUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/tuple/adapter/TupleBridgeQuad.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/tuple/adapter/TupleBridgeTriple.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/update/UpdateRequestTransform.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/update/UpdateRequestTransformBuilder.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/update/UpdateRequestTransformFromOpTransform.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/update/UpdateRequestTransformList.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/update/UpdateRequestUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/update/UpdateTransform.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/update/UpdateTransformVisitor.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/update/UpdateUtils.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/var/VarGeneratorBlacklist.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/var/VarGeneratorImpl2.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/arq/util/var/Vars.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/model/shacl/domain/ShHasPrefixes.java` | jenax-models-parent/jenax-models-shacl |
| `org/aksw/jenax/model/shacl/domain/ShPrefixDeclaration.java` | jenax-models-parent/jenax-models-shacl |
| `org/aksw/jenax/model/shacl/domain/ShPrefixMapping.java` | jenax-models-parent/jenax-models-shacl |
| `org/aksw/jenax/model/shacl/domain/ShTerms.java` | jenax-models-parent/jenax-models-shacl |
| `org/aksw/jenax/model/shacl/util/ShPrefixUtils.java` | jenax-models-parent/jenax-models-shacl |
| `org/aksw/jenax/model/udf/api/InverseDefinition.java` | jenax-models-parent/jenax-models-udf |
| `org/aksw/jenax/model/udf/api/UdfDefinition.java` | jenax-models-parent/jenax-models-udf |
| `org/aksw/jenax/model/udf/api/UdfVocab.java` | jenax-models-parent/jenax-models-udf |
| `org/aksw/jenax/model/udf/api/UserDefinedFunctionResource.java` | jenax-models-parent/jenax-models-udf |
| `org/aksw/jenax/model/udf/util/UserDefinedFunctions.java` | jenax-models-parent/jenax-models-udf |
| `org/aksw/jenax/norse/term/core/NorseTerms.java` | jenax-norse-parent/jenax-norse-terms |
| `org/aksw/jenax/norse/term/udf/NorseTermsUdf.java` | jenax-norse-parent/jenax-norse-terms |
| `org/aksw/jenax/stmt/core/SparqlParserConfig.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/SparqlStmt.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/SparqlStmtBase.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/SparqlStmtMgr.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/SparqlStmtParser.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/SparqlStmtParserImpl.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/SparqlStmtQuery.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/SparqlStmtTransform.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/SparqlStmtTransformViaRewrite.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/SparqlStmtTransforms.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/SparqlStmtUnknown.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/SparqlStmtUpdate.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/core/StmtSupplierBase.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/parser/query/QuerySupplierImpl.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/parser/query/SparqlQueryParser.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/parser/query/SparqlQueryParserImpl.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/parser/update/SparqlUpdateParser.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/parser/update/SparqlUpdateParserImpl.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/parser/update/UpdateSupplierImpl.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/resultset/SPARQLResultEx.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/resultset/SPARQLResultSink.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/resultset/SPARQLResultSinkPrint.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/resultset/SPARQLResultSinkQuads.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/resultset/SPARQLResultVisitor.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/util/QueryParseExceptionUtils.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/util/SparqlStmtIterator.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/stmt/util/SparqlStmtUtils.java` | jenax-arq-parent/jenax-arq-stmt |
| `org/aksw/jenax/util/backport/syntaxtransform/ElementTransformIdentity.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/util/backport/syntaxtransform/ElementTransformer.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/util/backport/syntaxtransform/ExprTransformApplyElementTransform.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/util/backport/syntaxtransform/ExprTransformNodeElement.java` | jenax-arq-parent/jenax-arq-utils |
| `org/aksw/jenax/util/backport/syntaxtransform/QueryTransformOps.java` | jenax-arq-parent/jenax-arq-utils |
| `org/apache/jena/sparql/syntax/syntaxtransform/QueryShallowCopyWithPresetPrefixes.java` | jenax-arq-parent/jenax-arq-utils (jena-namespace backport) |

## Changes made while stripping this module (post-copy)

- **Removed upstream dead code:** the `org.aksw.commons.util.range` package (only one call site remained, replaced by a hand-written `LongRange`), unused comparison/view methods in `MapUtils` / `SetUtils` / `IterableUtils`, and `DefaultPrefixes.toImproveInTheFuture`.
- **Bidirectional maps** use commons-collections4's `BidiMap` / `DualHashBidiMap` (transitive via Jena) where upstream used guava's `BiMap`.
- **De-guava'd:** all remaining `com.google.common.*` usages were replaced with JDK code or small stand-ins in `org.aksw.jena.proxy.transform.support` (`JdkStreams`, `AbstractIterator`, `Preconditions`, `LongRange`); guava's cache use became Caffeine (transitive via Jena).
- **UDF/macro views are hand-written** (`org.aksw.jena.proxy.transform.udf.*`, registered via `META-INF/services/org.apache.jena.sys.JenaSubsystemLifecycle`) replacing jenax-reprogen code generation.

Files removed after being copied: `org/aksw/commons/util/range/BoundTypeUtils.java`, `org/aksw/commons/util/range/Cmp.java`, `org/aksw/commons/util/range/CmpFactory.java`, `org/aksw/commons/util/range/CountInfo.java`, `org/aksw/commons/util/range/Endpoint.java`, `org/aksw/commons/util/range/LongRanges.java`, `org/aksw/commons/util/range/PageHelper.java`, `org/aksw/commons/util/range/PageHelperImpl.java`, `org/aksw/commons/util/range/PageInfo.java`, `org/aksw/commons/util/range/RangeMapUtils.java`, `org/aksw/commons/util/range/RangeTreeNode.java`, `org/aksw/commons/util/range/RangeUtils.java`
