// Fallback definitions of the si_* surface, used only when rust-core has not been
// cross-compiled yet (see CMakeLists.txt). Every call reports "core not linked" so the
// UI is honest about what it is showing instead of pretending to sign anything.

#include "sideinstaller.h"

#include <cstdlib>
#include <cstring>
#include <string>

namespace {
char *dup(const std::string &s) {
    char *p = static_cast<char *>(std::malloc(s.size() + 1));
    if (p == nullptr) return nullptr;
    std::memcpy(p, s.c_str(), s.size() + 1);
    return p;
}
const char *kNoCore = "rust-core not linked: run scripts/build-rust-android.sh";
}  // namespace

extern "C" {

int32_t si_log_init(SILogCallback cb, void *ctx) {
    if (cb != nullptr) cb(ctx, "[stub] rust-core not linked");
    return 0;
}

void si_log_set_verbose(int32_t) {}
char *si_ping(void) { return dup(kNoCore); }
void si_string_free(char *p) { std::free(p); }

int32_t si_pairing_run_host(const char *, uint16_t, const char *, const char *, const char *,
                            const char *, const char *, SIPairReadyCb, SIPairPinCb, void *,
                            const SIPairCancel *, SIPairResult *out) {
    if (out != nullptr) out->error = dup(kNoCore);
    return 1;
}
void si_pairing_result_free(SIPairResult *r) {
    if (r == nullptr) return;
    std::free(r->error);
    std::free(r->device_name);
    std::free(r->device_model);
    std::free(r->device_udid);
    std::free(r->pairing_file_path);
    std::free(r->host_alt_irk_hex);
    std::free(r->device_address);
}
SIPairCancel *si_pairing_cancel_new(void) { return nullptr; }
void si_pairing_cancel(const SIPairCancel *) {}
void si_pairing_cancel_free(SIPairCancel *) {}

int32_t si_find_pairing_port(const char *, const uint16_t *, size_t, uint16_t *out_port,
                             char **out_summary) {
    if (out_port != nullptr) *out_port = 0;
    if (out_summary != nullptr) *out_summary = dup(kNoCore);
    return 2;
}

int32_t si_probe_pairing_port(const char *, uint16_t, char **out_summary) {
    if (out_summary != nullptr) *out_summary = dup(kNoCore);
    return 4;
}

int32_t si_apple_signin(const char *, const char *, const char *, const char *, const char *,
                        int32_t, const char *, SITwoFactorCb, SITeamCb, void *, SignSession **,
                        char **out_summary, char **out_error) {
    if (out_summary != nullptr) *out_summary = nullptr;
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

int32_t si_sign_ipa(SignSession *, const char *, const char *, const char *, const char *, int32_t,
                    int32_t, char **, char **out_error) {
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

int32_t si_signing_account(SignSession *, char **, char **out_error) {
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

int32_t si_account_config(SignSession *, char **, char **out_error) {
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

int32_t si_appid_quota(SignSession *, const char *, char **, char **out_error) {
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

void si_sign_session_free(SignSession *) {}

int32_t si_forget_apple_session(const char *, const char *) { return 0; }

int32_t si_cert_signin(const char *, const char *, const char *, const char *, const char *,
                       const char *, SITwoFactorCb, SITeamCb, void *, CertSession **,
                       char **out_summary, char **out_error) {
    if (out_summary != nullptr) *out_summary = nullptr;
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

int32_t si_cert_list(CertSession *, char **, char **out_error) {
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

int32_t si_cert_revoke(CertSession *, const char *, char **out_error) {
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

int32_t si_cert_import(CertSession *, const uint8_t *, size_t, const char *, char **,
                       char **out_error) {
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

int32_t si_cert_export(CertSession *, const char *, const char *, const char *, char **out_error) {
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

void si_cert_session_free(CertSession *) {}

int32_t si_appid_list(CertSession *, char **, char **out_error) {
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

int32_t si_appid_enable(CertSession *, const char *, const char *, char **, char **out_error) {
    if (out_error != nullptr) *out_error = dup(kNoCore);
    return 1;
}

}  // extern "C"
