#ifndef FTLC_ICONV_H
#define FTLC_ICONV_H
#include <stddef.h>
#include "system.h"
FTLC_BEGIN
typedef void* iconv_t;
FTLC_SYSTEM(iconv_open) iconv_t iconv_open(const char* to, const char* from);
FTLC_SYSTEM(iconv) size_t iconv(iconv_t c, char** in, size_t* in_left, char** out, size_t* out_left);
FTLC_SYSTEM(iconv_close) int iconv_close(iconv_t c);
FTLC_END
#endif
