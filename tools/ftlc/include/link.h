#ifndef FTLC_LINK_H
#define FTLC_LINK_H
#include "elf.h"
#define ElfW(type) Elf64_##type
struct link_map {
  Elf64_Addr l_addr;
  char* l_name;
  Elf64_Dyn* l_ld;
  struct link_map *l_next, *l_prev;
};
struct r_debug {
  int r_version;
  struct link_map* r_map;
  Elf64_Addr r_brk;
  enum { RT_CONSISTENT, RT_ADD, RT_DELETE } r_state;
  Elf64_Addr r_ldbase;
};
#endif
