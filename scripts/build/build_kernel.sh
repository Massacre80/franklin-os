#!/bin/bash
echo $$ > ~/aosp17_work/build_kernel.pid
cd ~/aosp17/kernel/platform/kernel-5.15
tools/bazel run --config=local //vendor/jio/franklin-build:franklin_dist -- --dist_dir=$HOME/aosp17_work/kdist_franklin
echo "KERNEL_BUILD_RC=$?"
