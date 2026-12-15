#ifndef TELOS_EXISTING_SERVER_POLICY_H
#define TELOS_EXISTING_SERVER_POLICY_H

// INVARIANT: automatic starts must not terminate a server another Android user is using.
class ExistingServerPolicy {
public:
    explicit ExistingServerPolicy(bool preserve) : preserve_(preserve) {}

    bool shouldTerminate() {
        found_ = true;
        return !preserve_;
    }

    bool shouldSkipLaunch() const { return preserve_ && found_; }

private:
    bool preserve_;
    bool found_ = false;
};

#endif
