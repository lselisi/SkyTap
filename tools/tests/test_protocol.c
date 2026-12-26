#include "protocol.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static int checks = 0;

static void check(int condition, const char *label) {
    checks++;
    if (!condition) {
        fprintf(stderr, "FAILED: %s\n", label);
        exit(1);
    }
}

static void expect_line(const char *input, int authed_in, enum stx_action action,
                        const char *reply, int close_after, int authed_out) {
    char buffer[256];
    check(strlen(input) < sizeof(buffer), "test input fits buffer");
    strcpy(buffer, input);
    int authed = authed_in;
    struct stx_parse_result result = skytap_protocol_parse(buffer, &authed);
    check(result.action == action, input);
    check(result.close_after == close_after, input);
    check(authed == authed_out, input);
    if (reply == NULL) {
        check(result.reply == NULL, input);
    } else {
        check(result.reply != NULL && strcmp(result.reply, reply) == 0, input);
    }
}

int main(void) {
    static const char valid_auth[] = STX_CMD_AUTH " " STX_AUTH_TOKEN "\n";
    static const char valid_auth_crlf[] = STX_CMD_AUTH " " STX_AUTH_TOKEN "\r\n";
    static const char valid_auth_no_nl[] = STX_CMD_AUTH " " STX_AUTH_TOKEN;
    static const char wrong_auth[] = STX_CMD_AUTH " wrong-token\n";
    static const char extra_suffix[] = STX_CMD_AUTH " " STX_AUTH_TOKEN " extra\n";

    expect_line("", 0, STX_ACTION_NONE, NULL, 0, 0);
    expect_line("\n", 0, STX_ACTION_NONE, NULL, 0, 0);
    expect_line("PING\n", 0, STX_ACTION_INVALID, STX_RESP_ERR "\n", 1, 0);
    expect_line(wrong_auth, 0, STX_ACTION_INVALID, STX_RESP_ERR "\n", 1, 0);
    expect_line(extra_suffix, 0, STX_ACTION_INVALID, STX_RESP_ERR "\n", 1, 0);
    expect_line("AUTH\n", 0, STX_ACTION_INVALID, STX_RESP_ERR "\n", 1, 0);
    expect_line(valid_auth, 0, STX_ACTION_AUTH_OK, STX_RESP_OK "\n", 0, 1);
    expect_line(valid_auth_crlf, 0, STX_ACTION_AUTH_OK, STX_RESP_OK "\n", 0, 1);
    expect_line(valid_auth_no_nl, 0, STX_ACTION_AUTH_OK, STX_RESP_OK "\n", 0, 1);

    expect_line("PING\n", 1, STX_ACTION_PING, STX_RESP_PONG "\n", 0, 1);
    expect_line("PING\r\n", 1, STX_ACTION_PING, STX_RESP_PONG "\n", 0, 1);
    expect_line("ping\n", 1, STX_ACTION_INVALID, STX_RESP_ERR "\n", 0, 1);
    expect_line("PING extra\n", 1, STX_ACTION_INVALID, STX_RESP_ERR "\n", 0, 1);
    expect_line("SD\n", 1, STX_ACTION_SHIFT_DOWN, NULL, 0, 1);
    expect_line("SU\n", 1, STX_ACTION_SHIFT_UP, NULL, 0, 1);
    expect_line("C\r\n", 1, STX_ACTION_INVALID, STX_RESP_ERR "\n", 0, 1);
    expect_line("C \n", 1, STX_ACTION_INVALID, STX_RESP_ERR "\n", 0, 1);
    expect_line(valid_auth, 1, STX_ACTION_INVALID, STX_RESP_ERR "\n", 0, 1);
    expect_line("\r\n", 1, STX_ACTION_NONE, NULL, 0, 1);
    expect_line("SD\rjunk\n", 1, STX_ACTION_INVALID, STX_RESP_ERR "\n", 0, 1);

    printf("ALL PROTOCOL TESTS PASSED (%d checks)\n", checks);
    return 0;
}
