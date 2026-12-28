#include <libgen.h>
#include <limits.h>
#include <mach-o/dyld.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

static void configure_logs(void) {
  const char *home = getenv("HOME");
  if (home == NULL || home[0] == '\0') {
    return;
  }

  char logs[PATH_MAX];
  char app_logs[PATH_MAX];
  char log_path[PATH_MAX];
  char previous_path[PATH_MAX];
  snprintf(logs, sizeof(logs), "%s/Library/Logs", home);
  snprintf(app_logs, sizeof(app_logs), "%s/My Agent Runner", logs);
  snprintf(log_path, sizeof(log_path), "%s/runner.log", app_logs);
  snprintf(previous_path, sizeof(previous_path), "%s/runner.log.1", app_logs);
  mkdir(logs, 0700);
  mkdir(app_logs, 0700);

  struct stat info;
  if (lstat(log_path, &info) == 0 && info.st_size > 5 * 1024 * 1024) {
    unlink(previous_path);
    rename(log_path, previous_path);
  }

  int fd = open(log_path, O_WRONLY | O_CREAT | O_APPEND | O_NOFOLLOW, 0600);
  if (fd < 0) {
    return;
  }
  dup2(fd, STDOUT_FILENO);
  dup2(fd, STDERR_FILENO);
  if (fd > STDERR_FILENO) {
    close(fd);
  }
  time_t now = time(NULL);
  fprintf(stderr, "\n[%lld] My Agent Runner starting\n", (long long)now);
  fflush(stderr);
}

int main(int argc, char **argv) {
  (void)argc;
  configure_logs();
  char executable[PATH_MAX];
  uint32_t size = sizeof(executable);
  if (_NSGetExecutablePath(executable, &size) != 0) {
    fputs("My Agent Runner launcher path is too long\n", stderr);
    return 1;
  }

  char macos[PATH_MAX];
  char contents[PATH_MAX];
  char frameworks[PATH_MAX];
  char resources[PATH_MAX];
  char core[PATH_MAX];
  snprintf(macos, sizeof(macos), "%s", dirname(executable));
  snprintf(contents, sizeof(contents), "%s", dirname(macos));
  snprintf(frameworks, sizeof(frameworks), "%s/Frameworks", contents);
  snprintf(resources, sizeof(resources), "%s/Resources", contents);
  snprintf(core, sizeof(core), "%s/MacOS/my-agent-runner-core", contents);

  setenv("DYLD_LIBRARY_PATH", frameworks, 1);
  setenv("MY_AGENT_RUNNER_ASSETS", resources, 1);
  execv(core, argv);
  perror("Could not start My Agent Runner");
  return 1;
}
