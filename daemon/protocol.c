#include "protocol.h"

#include <string.h>

static struct stx_parse_result make_result(enum stx_action action, const char *reply, int close_after) {
    struct stx_parse_result result;
    result.action = action;
    result.reply = reply;
    result.close_after = close_after;
    return result;
}

struct stx_parse_result skytap_protocol_parse(char *line, int *authed) {
    size_t len = strlen(line);
    while (len > 0 && (line[len - 1] == '\r' || line[len - 1] == '\n')) {
        line[--len] = '\0';
    }
    if (len == 0) {
        return make_result(STX_ACTION_NONE, NULL, 0);
    }

    if (!*authed) {
        const char *prefix = STX_CMD_AUTH " ";
        const size_t prefix_len = sizeof(STX_CMD_AUTH " ") - 1;
        if (strncmp(line, prefix, prefix_len) == 0 && strcmp(line + prefix_len, STX_AUTH_TOKEN) == 0) {
            *authed = 1;
            return make_result(STX_ACTION_AUTH_OK, STX_RESP_OK "\n", 0);
        }
        return make_result(STX_ACTION_INVALID, STX_RESP_ERR "\n", 1);
    }

    if (strcmp(line, STX_CMD_PING) == 0) {
        return make_result(STX_ACTION_PING, STX_RESP_PONG "\n", 0);
    }
    if (strcmp(line, STX_CMD_SHIFT_DOWN) == 0) {
        return make_result(STX_ACTION_SHIFT_DOWN, NULL, 0);
    }
    if (strcmp(line, STX_CMD_SHIFT_UP) == 0) {
        return make_result(STX_ACTION_SHIFT_UP, NULL, 0);
    }
    if (strcmp(line, STX_CMD_C) == 0) {
        return make_result(STX_ACTION_PRESS_C, NULL, 0);
    }
    return make_result(STX_ACTION_INVALID, STX_RESP_ERR "\n", 0);
}
