# Use in an isolated Renode session only, after independently verifying
# the entry point and the address mapping. GDB must support PowerPC.
# Set a single read watchpoint per invocation: support and limits depend
# on the Renode build. These candidate addresses are not OBD identifiers.
define ff201
  rwatch *(unsigned char*)0x48328
end
define ff20220
  rwatch *(unsigned char*)0x48329
end
define ff330
  rwatch *(unsigned char*)0x29b3e
end
define ff3145
  rwatch *(unsigned short*)0x4831e
end
define ff3146
  rwatch *(unsigned short*)0x4831c
end
define ff3147
  rwatch *(unsigned int*)0x48310
end
define ff3148
  rwatch *(unsigned int*)0x48314
end
# After a stop: info registers; x/4i $pc; bt (if usable).
# No target remote, continue, mutation, or automatic upload in this file.
