#ifndef LT_NATIVE_TRACE_H
#define LT_NATIVE_TRACE_H

/* Release build: expand all trace macros to nothing so zero trace strings enter .rdata. */
#define lt_ntrace_init() ((void)0)
#define lt_ntrace_msg(msg) ((void)0)
#define lt_ntrace_kv_u(tag, k1, v1, k2, v2, k3, v3) ((void)0)
#define lt_ntrace_kv_s(tag, k1, s1, k2, v2, k3, v3) ((void)0)

#endif
