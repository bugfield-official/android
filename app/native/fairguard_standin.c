/* Stand-in for libFairGuard.so: the three entry points the game calls (GameProtectUnity
 * P/Invokes), doing nothing. Callers treat 0 / NULL as "no FairGuard data", the same path
 * the PC build takes with its built-in stub. */
#include <stdint.h>

#define EXPORT __attribute__((visibility("default")))

EXPORT int32_t cxa_current_primary_free_exception(int32_t fun, int32_t a1, int32_t a2, int32_t a3,
                                                   int64_t l1, const char *s, void *p)
{ (void)fun; (void)a1; (void)a2; (void)a3; (void)l1; (void)s; (void)p; return 0; }

EXPORT int32_t cxa_current_primary_set_exception(int32_t fun, int32_t a1, const char *s1, const char *s2,
                                                  const char *s3, const char *s4, const char *s5,
                                                  const char *s6)
{ (void)fun; (void)a1; (void)s1; (void)s2; (void)s3; (void)s4; (void)s5; (void)s6; return 0; }

EXPORT void *cxa_current_primary_mal_exception(int32_t fun, int32_t a1, int32_t a2, int32_t a3,
                                                int64_t l1, const char *s, const uint8_t *b)
{ (void)fun; (void)a1; (void)a2; (void)a3; (void)l1; (void)s; (void)b; return 0; }
