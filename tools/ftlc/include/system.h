#ifndef FTLC_SYSTEM_H
#define FTLC_SYSTEM_H
#define FTLC_SYSTEM(name) __attribute__((import_module("libc.so.6"), import_name(#name)))
#ifdef __cplusplus
#define FTLC_BEGIN extern "C" {
#define FTLC_END }
#else
#define FTLC_BEGIN
#define FTLC_END
#endif
#endif
