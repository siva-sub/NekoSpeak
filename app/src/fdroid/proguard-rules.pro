# R8 sometimes narrows the last argument to ContinuationImpl in only one of
# two otherwise identical builds. Preserve the signature, not the names.
-keep,allowobfuscation class kotlinx.coroutines.flow.FlowKt__LimitKt {
    public static java.lang.Object access$emitAbort$FlowKt__LimitKt(kotlinx.coroutines.flow.FlowCollector, java.lang.Object, java.lang.Object, kotlin.coroutines.Continuation);
    private static java.lang.Object emitAbort$FlowKt__LimitKt(kotlinx.coroutines.flow.FlowCollector, java.lang.Object, java.lang.Object, kotlin.coroutines.Continuation);
}
