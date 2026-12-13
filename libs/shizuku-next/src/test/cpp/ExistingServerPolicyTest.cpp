#include "existing_server_policy.h"
#include <cassert>

int main() {
    ExistingServerPolicy automatic_without_server(true);
    assert(!automatic_without_server.shouldSkipLaunch());

    ExistingServerPolicy automatic_with_server(true);
    assert(!automatic_with_server.shouldTerminate());
    assert(!automatic_with_server.shouldTerminate());
    assert(automatic_with_server.shouldSkipLaunch());

    ExistingServerPolicy explicit_start(false);
    assert(explicit_start.shouldTerminate());
    assert(!explicit_start.shouldSkipLaunch());
}
