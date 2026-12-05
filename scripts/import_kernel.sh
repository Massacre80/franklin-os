#!/bin/bash
# Import a Kleaf franklin_dist into device/jio/franklin/prebuilt/kernel. Module set = current prebuilt set
# (minus anything listed in $DROP), every file must exist in the dist. Regenerates SHA256SUMS.
set -e
D=${1:-$HOME/aosp17_work/kdist_franklin}; P=$HOME/aosp17/device/jio/franklin/prebuilt/kernel
DROP="user_fault.ko"
[ -f $D/Image.gz ] || { echo "no Image.gz in $D"; exit 1; }
cp $D/Image.gz $P/Image.gz
cp $D/g12a_s905x2_u212_franklin.dtb $P/dtb/
for m in $(ls $P/modules); do
  case " $DROP " in *" $m "*) rm -f $P/modules/$m; echo "dropped $m"; continue;; esac
  src=$(find $D -maxdepth 3 -name "$m" | head -1); [ -n "$src" ] || { echo "MISSING in dist: $m"; exit 1; }
  cp "$src" $P/modules/$m
done
for l in modules.load system_dlkm.modules.load; do [ -f $D/$l ] && cp $D/$l $P/$l; done
grep -q user_fault $P/modules.load && { echo "dist modules.load still lists user_fault"; exit 1; }
(cd $P; sha256sum Image.gz; cd dtb; sha256sum *.dtb; cd ../modules; sha256sum *.ko) > $P/SHA256SUMS
bash $HOME/aosp17/device/jio/franklin/dtbloader/build.sh $P/Image.gz $P/dtb/g12a_s905x2_u212_franklin.dtb $P/Image-dtbloader.gz
(cd $P; sha256sum Image-dtbloader.gz) >> $P/SHA256SUMS
echo "imported: Image.gz $(stat -c %s $P/Image.gz) bytes, $(ls $P/modules | wc -l) modules"
