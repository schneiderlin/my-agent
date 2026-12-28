#!/usr/bin/env bash
# Build the local BAML Java SDK used by the Missionary backend, once per
# machine/arch. Output lands in the repo-root .runtime/ directory, which is
# gitignored and host specific.
set -euo pipefail

project="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo="$(cd "$project/../.." && pwd)"
baml_root="${SYNAPSE_BAML_FORK_ROOT:-$repo/../baml}"
build="$repo/.runtime/baml-relay"

# The generated Java bridge loads its native library from the classpath resource
# /native/{os}-{arch}/<libname>, so the build host decides both names.
case "$(uname -s)" in
  Darwin) native_os="macos" native_lib="libbridge_java.dylib" ;;
  Linux) native_os="linux" native_lib="libbridge_java.so" ;;
  *)
    echo "Unsupported host OS for the Java bridge: $(uname -s)" >&2
    exit 2
    ;;
esac
case "$(uname -m)" in
  x86_64 | amd64) native_arch="x86_64" ;;
  arm64 | aarch64) native_arch="aarch64" ;;
  *)
    echo "Unsupported host architecture: $(uname -m)" >&2
    exit 2
    ;;
esac
native_dir="$build/classes/native/$native_os-$native_arch"

# Bytecode and native runtime must come from the same toolchain commit.
export RUSTUP_TOOLCHAIN="${RUSTUP_TOOLCHAIN:-1.98.0}"
export RUSTFLAGS="${RUSTFLAGS:+$RUSTFLAGS }--remap-path-prefix=$HOME=/build --remap-path-prefix=$baml_root=/baml"
cargo build --locked --release -p baml_cli -p bridge_java \
  --manifest-path "$baml_root/baml_language/Cargo.toml"
rm -rf "$build/classes" "$build/sdk"
mkdir -p "$build/project" "$native_dir"
cp "$project/baml-java.toml" "$build/project/baml.toml"
# Refresh this disposable source copy so deleted relay files cannot linger.
rm -rf "$build/project/baml_src"
cp -R "$repo/components/baml-relay/baml_src" "$build/project/baml_src"
"$repo/bin/baml" generate --project-dir "$build/project" --agent-skill-check off

classpath="$(cd "$project" && clojure -Sdeps '{:deps {org.jspecify/jspecify {:mvn/version "1.0.0"}}}' -Spath)"
find "$baml_root/baml_language/sdks/java/baml_bridge/src/main/java" "$build/sdk" \
  -name '*.java' > "$build/sources.txt"
javac --release 17 -cp "$classpath" -d "$build/classes" @"$build/sources.txt"
cp "$baml_root/baml_language/target/release/$native_lib" "$native_dir/"
if [[ $native_os == macos ]]; then
  install_name_tool -id "@rpath/$native_lib" "$native_dir/$native_lib"
  codesign --force --sign - "$native_dir/$native_lib"
fi
echo "BAML Java SDK ready in $build"
