#ifndef FTLC_SEARCH_H
#define FTLC_SEARCH_H
#include <stddef.h>
#include "system.h"
FTLC_BEGIN
typedef struct entry { char* key; void* data; } ENTRY;
typedef enum { FIND, ENTER } ACTION;
struct hsearch_data { void* table; unsigned int size, filled; };
FTLC_SYSTEM(hcreate_r) int hcreate_r(size_t count, struct hsearch_data* table);
FTLC_SYSTEM(hsearch_r) int hsearch_r(ENTRY item, ACTION action, ENTRY** found, struct hsearch_data* table);
FTLC_SYSTEM(hdestroy_r) void hdestroy_r(struct hsearch_data* table);
FTLC_END
#endif
