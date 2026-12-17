#ifndef SKYTAP_PROTOCOL_PARSER_H
#define SKYTAP_PROTOCOL_PARSER_H

#include "skytap_protocol.h"

enum stx_action {
    STX_ACTION_NONE = 0,
    STX_ACTION_AUTH_OK,
    STX_ACTION_PING,
    STX_ACTION_SHIFT_DOWN,
    STX_ACTION_SHIFT_UP,
    STX_ACTION_PRESS_C,
    STX_ACTION_INVALID
};

struct stx_parse_result {
    enum stx_action action;
    const char *reply;
    int close_after;
};

struct stx_parse_result skytap_protocol_parse(char *line, int *authed);

#endif
