package com.rootterm.launcher.shell

import android.content.Context
import android.util.Base64
import com.rootterm.launcher.data.ActiveLinuxWindow
import com.rootterm.launcher.data.LinuxWindowRegistry
import com.rootterm.launcher.data.ServiceAutostartDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class DebianIdentityInfo(
    val hostname: String = "scara-linux",
    val defaultUser: String = "root",
    val users: List<String> = emptyList(),
    val enabledServices: List<String> = emptyList(),
    val runningServices: List<String> = emptyList()
)

class DebianChrootManager(private val context: Context) {

    companion object {
        const val ROOTFS_DIR = "/data/local/debian-trixie"
        const val TRIXIE_ARM64_URL =
            "https://github.com/termux/proot-distro/releases/download/v4.29.0/debian-trixie-aarch64-pd-v4.29.0.tar.xz"
        private const val SYSTEMD_STARTUP_ENABLED = false
        private const val AUTO_START_SERVICES_FILE = "$ROOTFS_DIR/etc/rootterm_autostart_services"
        private val APP_MANAGED_SERVICES = ServiceAutostartDatabase.SUPPORTED_SERVICES
        private val XAMPP_SERVICES = listOf("apache2", "mariadb")
    }

    private val serviceAutostartDatabase = ServiceAutostartDatabase(context)

    suspend fun isInstalled(): Boolean = withContext(Dispatchers.IO) {
        runRootQuiet("test -x $ROOTFS_DIR/bin/bash || test -x $ROOTFS_DIR/usr/bin/bash")
    }

    suspend fun isIdentityConfigured(): Boolean = withContext(Dispatchers.IO) {
        runRootQuiet("test -f $ROOTFS_DIR/etc/rootterm_configured_v3")
    }

    suspend fun isGuiInstalled(): Boolean = withContext(Dispatchers.IO) {
        runRootQuiet("test -x $ROOTFS_DIR/usr/bin/openbox && test -x $ROOTFS_DIR/usr/bin/Xtigervnc")
    }

    suspend fun ensureMountedAndConfigured(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!isInstalled()) {
            return@withContext false to "Debian Trixie rootfs not found at $ROOTFS_DIR"
        }

        val port = AndroidBridgeServer.PORT
        val bridgeToken = AndroidBridgeServer.sessionToken
        val d = '$'
        val mountScript = """
            for path in \
                '$ROOTFS_DIR/dev/pts' \
                '$ROOTFS_DIR/dev/shm' \
                '$ROOTFS_DIR/dev' \
                '$ROOTFS_DIR/proc' \
                '$ROOTFS_DIR/sys' \
                '$ROOTFS_DIR/sdcard'; do
                if [ -L "${'$'}path" ]; then
                    echo "Refusing unexpected symlink at old Debian mount target: ${'$'}path" >&2
                    exit 1
                fi
            done
            for path in \
                '$ROOTFS_DIR/dev/pts' \
                '$ROOTFS_DIR/dev/shm' \
                '$ROOTFS_DIR/dev' \
                '$ROOTFS_DIR/proc' \
                '$ROOTFS_DIR/sys' \
                '$ROOTFS_DIR/sdcard'; do
                if mountpoint -q "${'$'}path"; then
                    umount "${'$'}path" || { echo "Could not detach old Debian mount: ${'$'}path" >&2; exit 1; }
                fi
            done
            if awk -v path='$ROOTFS_DIR' '$1 == path && $2 == path { found=1 } END { exit !found }' /proc/mounts; then
                umount '$ROOTFS_DIR' || { echo "Could not detach old Debian rootfs bind mount" >&2; exit 1; }
            fi

            for path in dev proc sys run tmp sdcard; do
                if [ -L '$ROOTFS_DIR'/"${'$'}path" ]; then
                    echo "Refusing unexpected symlink at Debian rootfs/${'$'}path" >&2
                    exit 1
                fi
                mkdir -p '$ROOTFS_DIR'/"${'$'}path" || exit 1
            done
            mkdir -p $ROOTFS_DIR/dev/pts $ROOTFS_DIR/dev/shm $ROOTFS_DIR/usr/local/bin $ROOTFS_DIR/etc/profile.d
            chmod 1777 $ROOTFS_DIR/tmp 2>/dev/null || true

            chmod 4755 $ROOTFS_DIR/usr/bin/sudo $ROOTFS_DIR/bin/su $ROOTFS_DIR/usr/bin/su 2>/dev/null || true

            # Auto-heal apt state jika corrupt akibat crash/reboot
            [ -s $ROOTFS_DIR/var/lib/apt/extended_states ] || echo "" > $ROOTFS_DIR/var/lib/apt/extended_states 2>/dev/null || true
            rm -f $ROOTFS_DIR/lib/lsb/init-functions.d/99-plymouth $ROOTFS_DIR/etc/init.d/plymouth* 2>/dev/null || true

            if [ ! -f $ROOTFS_DIR/etc/resolv.conf ] || ! grep -q "8.8.8.8" $ROOTFS_DIR/etc/resolv.conf; then
                printf "nameserver 8.8.8.8\nnameserver 1.1.1.1\n" > $ROOTFS_DIR/etc/resolv.conf
            fi
            if [ ! -f $ROOTFS_DIR/etc/hosts ]; then
                printf "127.0.0.1 localhost\n::1 localhost\n" > $ROOTFS_DIR/etc/hosts
            fi
            DEFAULT_USER=${d}(cat $ROOTFS_DIR/etc/rootterm_default_user 2>/dev/null | tr -d '\r\n')
            mkdir -p $ROOTFS_DIR/etc/apt/apt.conf.d
            echo 'APT::Sandbox::User "root";' > $ROOTFS_DIR/etc/apt/apt.conf.d/01android

            if [ -f $ROOTFS_DIR/usr/local/bin/systemctl ] && grep -q "systemctl-bridge" $ROOTFS_DIR/usr/local/bin/systemctl; then
                    rm -f $ROOTFS_DIR/usr/local/bin/systemctl
            fi
            mkdir -p $ROOTFS_DIR/usr/local/sbin $ROOTFS_DIR/etc

            cat << 'ROOTTERM_SERVICE_EOF' > $ROOTFS_DIR/usr/local/sbin/rootterm-service
#!/bin/sh
set -u
PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
export PATH

ACTION="${d}1"
UNIT="${d}2"
AUTO_FILE=/etc/rootterm_autostart_services
SERVICES="mariadb apache2 ssh cron"

normalize_unit() {
    UNIT="${d}1"
    UNIT="${d}{UNIT%.service}"
    [ "${d}UNIT" = "sshd" ] && UNIT=ssh
    case "${d}UNIT" in
        apache2|mariadb|ssh|cron) ;;
        *) echo "Unsupported service: ${d}UNIT" >&2; return 1 ;;
    esac
    [ -x "/etc/init.d/${d}UNIT" ] || {
        echo "Service ${d}UNIT is not installed." >&2
        return 1
    }
}

is_enabled() {
    grep -Fxq "${d}1" "${d}AUTO_FILE" 2>/dev/null
}

run_isolated_init() {
    SERVICE="${d}1"
    OP="${d}2"
    [ -x /usr/bin/unshare ] && [ -x /usr/bin/setpriv ] || {
        echo "util-linux unshare and setpriv are required." >&2
        return 1
    }
    /usr/bin/unshare --mount --fork /bin/sh -c '
        set -eu
        PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
        export PATH
        for path in /dev /proc /sys /tmp /run; do
            [ ! -L "${d}path" ] && [ -d "${d}path" ] || {
                echo "Unsafe or missing Debian mountpoint: ${d}path" >&2
                exit 1
            }
        done
        mount --make-rprivate / || exit 1
        mount -t proc -o nosuid,nodev,noexec proc /proc || exit 1
        mount -t tmpfs -o mode=755,nosuid tmpfs /dev || exit 1
        mkdir -p /dev/pts /dev/shm || exit 1
        mknod -m 666 /dev/null c 1 3 || exit 1
        mknod -m 666 /dev/zero c 1 5 || exit 1
        mknod -m 666 /dev/random c 1 8 || exit 1
        mknod -m 666 /dev/urandom c 1 9 || exit 1
        mount -t devpts -o newinstance,mode=0620,ptmxmode=0666 devpts /dev/pts || exit 1
        ln -sf pts/ptmx /dev/ptmx
        ln -sf /proc/self/fd /dev/fd
        ln -sf /proc/self/fd/0 /dev/stdin
        ln -sf /proc/self/fd/1 /dev/stdout
        ln -sf /proc/self/fd/2 /dev/stderr
        mount -t tmpfs -o mode=1777,nosuid,nodev,size=32M tmpfs /dev/shm || exit 1
        mount -t sysfs -o ro,nosuid,nodev,noexec sysfs /sys || exit 1
        mount --bind /proc/sys /proc/sys || exit 1
        mount -o remount,bind,ro /proc/sys || exit 1
        mount -t tmpfs -o mode=1777,nosuid,nodev,size=128M tmpfs /tmp || exit 1
        exec /usr/bin/setpriv --bounding-set=-sys_boot,-sys_admin \
            /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
            /bin/sh "/etc/init.d/${d}1" "${d}2"
    ' rootterm-init "${d}SERVICE" "${d}OP"
}

is_running() {
    run_isolated_init "${d}1" status >/dev/null 2>&1
}

run_init() {
    SERVICE="${d}1"
    OP="${d}2"
    if [ "${d}SERVICE" = apache2 ] &&
       { [ "${d}OP" = start ] || [ "${d}OP" = restart ]; } &&
       [ -x /etc/init.d/mariadb ] && ! is_running mariadb; then
        /usr/local/sbin/rootterm-service start mariadb || return ${d}?
    fi
    if [ "${d}SERVICE" = mariadb ] && [ "${d}OP" = stop ] &&
       [ -x /etc/init.d/apache2 ] && is_running apache2; then
        /usr/local/sbin/rootterm-service stop apache2 || return ${d}?
    fi
    if [ "${d}SERVICE" = mariadb ] && [ "${d}OP" = start ]; then
        [ ! -L /run ] || { echo "Unsafe /run symlink; refusing MariaDB start." >&2; return 1; }
        mkdir -p /run/mysqld || return ${d}?
        chown mysql:mysql /run/mysqld || return ${d}?
    fi
    if [ "${d}SERVICE" = ssh ] && [ "${d}OP" = start ]; then
        [ ! -L /run ] || { echo "Unsafe /run symlink; refusing SSH start." >&2; return 1; }
        mkdir -p /run/sshd || return ${d}?
        chmod 0755 /run/sshd || return ${d}?
    fi
    run_isolated_init "${d}SERVICE" "${d}OP"
}

enable_service() {
    mkdir -p /etc
    touch "${d}AUTO_FILE"
    if [ "${d}1" = apache2 ] && [ -x /etc/init.d/mariadb ]; then
        grep -Fxq mariadb "${d}AUTO_FILE" || printf '%s\n' mariadb >> "${d}AUTO_FILE"
    fi
    grep -Fxq "${d}1" "${d}AUTO_FILE" || printf '%s\n' "${d}1" >> "${d}AUTO_FILE"
}

disable_service() {
    [ -f "${d}AUTO_FILE" ] || return 0
    grep -Fxv "${d}1" "${d}AUTO_FILE" > "${d}AUTO_FILE.tmp" || true
    mv "${d}AUTO_FILE.tmp" "${d}AUTO_FILE"
}

case "${d}ACTION" in
    start|stop|restart|status|enable|disable|is-active|is-enabled)
        normalize_unit "${d}UNIT" || exit 1
        case "${d}ACTION" in
            start)             run_init "${d}UNIT" start ;;
            stop) run_init "${d}UNIT" stop ;;
            restart) run_init "${d}UNIT" restart ;;
            status) run_init "${d}UNIT" status ;;
            enable) enable_service "${d}UNIT" ;;
            disable) disable_service "${d}UNIT" ;;
            is-active)
                is_running "${d}UNIT" && echo active || { echo inactive; exit 3; }
                ;;
            is-enabled)
                is_enabled "${d}UNIT" && echo enabled || { echo disabled; exit 1; }
                ;;
        esac
        ;;
    list-units|list-unit-files)
        for service in ${d}SERVICES; do
            if [ -x "/etc/init.d/${d}service" ]; then
                if [ "${d}ACTION" = list-unit-files ]; then
                    is_enabled "${d}service" && state=enabled || state=disabled
                    printf '%-24s%s\n' "${d}service.service" "${d}state"
                elif is_running "${d}service"; then
                    printf '%-24sloaded active running Debian service\n' "${d}service.service"
                fi
            fi
        done
        ;;
    daemon-reload)
        echo "RootTerm service definitions are read directly; daemon-reload is a no-op."
        ;;
    poweroff|reboot|halt|shutdown)
        echo "Device power operations are blocked from Debian." >&2
        exit 1
        ;;
    *)
        echo "Supported: start|stop|restart|status|enable|disable|is-active|is-enabled|list-units|list-unit-files" >&2
        exit 2
        ;;
esac
ROOTTERM_SERVICE_EOF
            chmod 0755 $ROOTFS_DIR/usr/local/sbin/rootterm-service

            cat << 'SYSTEMCTL_EOF' > $ROOTFS_DIR/usr/local/bin/systemctl
#!/bin/sh
ACTION=""
NOW=0
while [ "${d}#" -gt 0 ] && [ -z "${d}ACTION" ]; do
    case "${d}1" in
        --no-pager|--no-block|--quiet|--now|--type=service|--state=running|--state=enabled)
            [ "${d}1" = --now ] && NOW=1
            shift
            ;;
        -*)
            echo "Unsupported systemctl option: ${d}1" >&2
            exit 2
            ;;
        *)
            ACTION="${d}1"
            shift
            ;;
    esac
done
case "${d}ACTION" in
    start|stop|restart|status|enable|disable|is-active|is-enabled)
        UNIT=""
        while [ "${d}#" -gt 0 ]; do
            case "${d}1" in
                --no-pager|--no-block|--quiet) shift ;;
                --now) NOW=1; shift ;;
                -*)
                    echo "Unsupported systemctl option: ${d}1" >&2
                    exit 2
                    ;;
                *)
                    UNIT="${d}1"
                    shift
                    break
                    ;;
            esac
        done
        [ -n "${d}UNIT" ] || { echo "A service name is required." >&2; exit 2; }
        case "${d}UNIT" in
            apache2|apache2.service|mariadb|mariadb.service|ssh|ssh.service|sshd|cron|cron.service) ;;
            apparmor|apparmor.service)
                echo "AppArmor requires kernel support and cannot be enabled by the Debian chroot service manager." >&2
                exit 1
                ;;
            snapd|snapd.service)
                echo "Snapd requires a compatible systemd and cgroup environment; it is not supported here." >&2
                exit 1
                ;;
            NetworkManager|NetworkManager.service|network-manager|network-manager.service)
                echo "Android manages host networking. NetworkManager inside this chroot cannot manage Android Wi-Fi and may conflict with it." >&2
                exit 1
                ;;
            wpa_supplicant|wpa_supplicant.service)
                echo "Android manages Wi-Fi authentication. Running wpa_supplicant inside this chroot may conflict with the host." >&2
                exit 1
                ;;
            *) echo "Unsupported service: ${d}UNIT" >&2; exit 2 ;;
        esac
        RESULT=${d}(/usr/local/bin/android "__ROOTTERM_SERVICE__ ${d}ACTION ${d}UNIT")
        ;;
    list-units|list-unit-files|daemon-reload)
        RESULT=${d}(/usr/local/bin/android "__ROOTTERM_SERVICE__ ${d}ACTION")
        ;;
    poweroff|reboot|halt|shutdown)
        echo "Device power operations are blocked from Debian." >&2
        exit 1
        ;;
    *)
        echo "systemctl compatibility supports Debian userspace services only." >&2
        exit 2
        ;;
esac
EXIT_CODE=${d}(printf '%s\n' "${d}RESULT" | sed -n 's/^__ROOTTERM_EXIT_CODE__:\\([0-9][0-9]*\\)${d}/\\1/p' | tail -n 1)
if [ -z "${d}EXIT_CODE" ]; then
    printf '%s\n' "${d}RESULT"
    echo "Service manager bridge did not return an exit status." >&2
    exit 1
fi
printf '%s\n' "${d}RESULT" | sed '/^__ROOTTERM_EXIT_CODE__:/d'
if [ "${d}NOW" -eq 1 ]; then
    case "${d}ACTION" in
        enable) exec /usr/local/bin/systemctl start "${d}UNIT" ;;
        disable) exec /usr/local/bin/systemctl stop "${d}UNIT" ;;
    esac
fi
exit "${d}EXIT_CODE"
SYSTEMCTL_EOF
            chmod 0755 $ROOTFS_DIR/usr/local/bin/systemctl

            cat << 'SERVICE_EOF' > $ROOTFS_DIR/usr/local/bin/service
#!/bin/sh
[ "${d}#" -ge 2 ] || { echo "Usage: service <name> <action>" >&2; exit 2; }
exec /usr/local/bin/systemctl "${d}2" "${d}1"
SERVICE_EOF
            chmod 0755 $ROOTFS_DIR/usr/local/bin/service

            # Auto xhost agar root & user biasa bebas membuka X11 display
            cat << 'XHOST_EOF' > $ROOTFS_DIR/etc/profile.d/xhost_any.sh
[ -n "${d}DISPLAY" ] && command -v xhost >/dev/null 2>&1 && xhost +local: >/dev/null 2>&1 || true
XHOST_EOF
            chmod 755 $ROOTFS_DIR/etc/profile.d/xhost_any.sh

            cat << 'ENTER_EOF' > $ROOTFS_DIR/usr/local/bin/enter-shell
#!/bin/sh
TARGET_USER="root"
if [ -f /etc/rootterm_default_user ]; then
    CAND=${d}(cat /etc/rootterm_default_user 2>/dev/null | tr -d '\r\n')
    [ -n "${d}CAND" ] && TARGET_USER="${d}CAND"
fi
USER_SHELL=${d}(awk -F: -v u="${d}TARGET_USER" '${d}1==u{print ${d}7}' /etc/passwd 2>/dev/null)
USER_HOME=${d}(awk -F: -v u="${d}TARGET_USER" '${d}1==u{print ${d}6}' /etc/passwd 2>/dev/null)
[ -x "${d}USER_SHELL" ] || USER_SHELL=/bin/bash
[ -n "${d}USER_HOME" ] || USER_HOME="/home/${d}TARGET_USER"
export SHELL="${d}USER_SHELL"
export HOME="${d}USER_HOME"
export USER="${d}TARGET_USER"
cd "${d}USER_HOME" 2>/dev/null || cd /
if [ "${d}TARGET_USER" = "root" ]; then
    exec "${d}USER_SHELL" -il
else
    exec su -l "${d}TARGET_USER" -s "${d}USER_SHELL" -w TERM,COLORTERM,DISPLAY,MOZ_FAKE_NO_SANDBOX
fi
ENTER_EOF
            chmod 755 $ROOTFS_DIR/usr/local/bin/enter-shell

            cat << 'APPIMG_EOF' > $ROOTFS_DIR/usr/local/bin/run-appimage
#!/bin/sh
[ -z "${d}1" ] && { echo "Usage: run-appimage <file.AppImage> [args...]"; exit 1; }
APP="${d}1"
shift
chmod +x "${d}APP" 2>/dev/null || true
APPIMAGE_EXTRACT_AND_RUN=1 exec "${d}APP" --no-sandbox "${d}@"
APPIMG_EOF
            chmod 755 $ROOTFS_DIR/usr/local/bin/run-appimage

            cat << 'SETUPLAMPP_EOF' > $ROOTFS_DIR/usr/local/bin/setup-lampp
#!/bin/sh
set -e
apt update
echo "phpmyadmin phpmyadmin/reconfigure-webserver multiselect apache2" | debconf-set-selections
echo "phpmyadmin phpmyadmin/dbconfig-install boolean false" | debconf-set-selections
DEBIAN_FRONTEND=noninteractive apt install -y apache2 mariadb-server php libapache2-mod-php php-mysql php-mbstring php-zip php-gd php-curl php-xml phpmyadmin
mkdir -p /opt/lampp/htdocs
sed -i 's|/var/www/html|/opt/lampp/htdocs|g' /etc/apache2/sites-available/000-default.conf
sed -i 's|/var/www/|/opt/lampp/|g' /etc/apache2/apache2.conf
echo "ServerName 127.0.0.1" > /etc/apache2/conf-available/servername.conf
a2enconf servername >/dev/null 2>&1 || true
[ -f /opt/lampp/htdocs/index.php ] || echo "<?php phpinfo(); ?>" > /opt/lampp/htdocs/index.php
if [ -f /etc/apache2/ports.conf ]; then
    sed -i 's|^[[:space:]]*Listen 80$|Listen 127.0.0.1:8080|' /etc/apache2/ports.conf
fi
if [ -f /etc/apache2/sites-available/000-default.conf ]; then
    sed -i 's|<VirtualHost \*:80>|<VirtualHost 127.0.0.1:8080>|' /etc/apache2/sites-available/000-default.conf
fi
if [ -f /etc/mysql/mariadb.conf.d/50-server.cnf ]; then
    if grep -q '^[#[:space:]]*bind-address' /etc/mysql/mariadb.conf.d/50-server.cnf; then
        sed -i 's|^[#[:space:]]*bind-address.*|bind-address = 127.0.0.1|' /etc/mysql/mariadb.conf.d/50-server.cnf
    else
        echo 'bind-address = 127.0.0.1' >> /etc/mysql/mariadb.conf.d/50-server.cnf
    fi
fi
usermod -aG aid_inet mysql 2>/dev/null || true
usermod -aG aid_inet www-data 2>/dev/null || true
cat << 'LAMPP_BIN' > /usr/local/bin/lampp
#!/bin/sh
mkdir -p /run/mysqld
chown -R mysql:mysql /run/mysqld /var/log/mysql /var/lib/mysql 2>/dev/null || true
case "${d}1" in
  start) /usr/local/sbin/rootterm-service start mariadb; /usr/local/sbin/rootterm-service start apache2 ;;
  stop) /usr/local/sbin/rootterm-service stop apache2; /usr/local/sbin/rootterm-service stop mariadb ;;
  restart) "${d}0" stop; "${d}0" start ;;
  status) /usr/local/sbin/rootterm-service status mariadb; /usr/local/sbin/rootterm-service status apache2 ;;
  *) echo "Usage: sudo lampp {start|stop|restart|status}"; exit 1 ;;
esac
LAMPP_BIN
chmod 755 /usr/local/bin/lampp
echo "[OK] LAMPP installed. Run: sudo lampp start (Android: http://127.0.0.1:8080)"
SETUPLAMPP_EOF
            chmod 755 $ROOTFS_DIR/usr/local/bin/setup-lampp

            cat << 'BRIDGE_EOF' > $ROOTFS_DIR/usr/local/bin/android
#!/bin/sh
if [ -n "${d}BASH_VERSION" ]; then
    if exec 3<>/dev/tcp/127.0.0.1/$port 2>/dev/null; then
        printf '%s|%s\n' '$bridgeToken' "${d}*" >&3
        cat <&3
        exec 3<&-
    else
        echo "[ERROR] Android bridge offline"
        exit 1
    fi
else
    exec /bin/bash -c "exec 3<>/dev/tcp/127.0.0.1/$port && printf '%s|%s\n' '$bridgeToken' \"${d}*\" >&3 && cat <&3 && exec 3<&-"
fi
BRIDGE_EOF
            chmod 755 $ROOTFS_DIR/usr/local/bin/android

            for bcmd in cmd am pm dumpsys settings getprop setprop wm input svc logcat; do
                printf '#!/bin/sh\nexec /usr/local/bin/android "%s %s"\n' "${d}bcmd" '${d}*' > "$ROOTFS_DIR/usr/local/bin/${d}bcmd"
                chmod 755 "$ROOTFS_DIR/usr/local/bin/${d}bcmd"
            done
            for bcmd in reboot poweroff shutdown; do
                printf '#!/bin/sh\necho "Device power commands are blocked from Debian." >&2\nexit 1\n' > "$ROOTFS_DIR/usr/local/bin/${d}bcmd"
                chmod 755 "$ROOTFS_DIR/usr/local/bin/${d}bcmd"
            done

            cat << 'APPS_EOF' > $ROOTFS_DIR/usr/local/bin/apps
#!/bin/sh
exec /usr/local/bin/android "__OPEN_APPS__"
APPS_EOF

            cat << 'DESKTOP_EOF' > $ROOTFS_DIR/usr/local/bin/desktop
#!/bin/sh
if [ -z "${d}*" ]; then
  exec /usr/local/bin/android "__WM_OPEN__"
else
  exec /usr/local/bin/android "__WM_OPEN__ ${d}*"
fi
DESKTOP_EOF

            cat << 'SETUP_GUI_EOF' > $ROOTFS_DIR/usr/local/bin/setup-gui
#!/bin/sh
exec /usr/local/bin/android "__SETUP_GUI__"
SETUP_GUI_EOF

            cat << 'OPEN_EOF' > $ROOTFS_DIR/usr/local/bin/open
#!/bin/sh
res=${d}(/usr/local/bin/android "__TRY_APP__ ${d}*")
case "${d}res" in
  __LAUNCHED__:*) echo "Launching ${d}{res#__LAUNCHED__:}" ;;
  *) echo "Application not found: ${d}*" ;;
esac
OPEN_EOF

            chmod 755 $ROOTFS_DIR/usr/local/bin/apps $ROOTFS_DIR/usr/local/bin/desktop $ROOTFS_DIR/usr/local/bin/setup-gui $ROOTFS_DIR/usr/local/bin/open

        """.trimIndent()

        val ok = runRootQuiet(mountScript)
        if (!ok) return@withContext false to "Failed to configure Debian Trixie rootfs."

        val sudoPolicyScript = """
            if [ ! -x '$ROOTFS_DIR/usr/bin/sudo' ]; then exit 0; fi
            chroot '$ROOTFS_DIR' /bin/sh -c '
                set -eu
                PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
                export PATH
                LEGACY=/etc/sudoers.d/zz-rootterm
                if [ -f "${'$'}LEGACY" ] &&
                   grep -q "^Defaults:[[:alnum:]_-]* !authenticate${'$'}" "${'$'}LEGACY" &&
                   grep -q "ALL=(ALL:ALL) NOPASSWD: ALL" "${'$'}LEGACY"; then
                    rm -f "${'$'}LEGACY"
                fi
                for SUDO_FILE in /etc/sudoers.d/*; do
                    [ -f "${'$'}SUDO_FILE" ] || continue
                    SUDO_NAME=${'$'}{SUDO_FILE##*/}
                    if grep -Fqx "# RootTerm managed sudo policy" "${'$'}SUDO_FILE"; then
                        :
                    elif grep -Fqx "${'$'}SUDO_NAME ALL=(ALL:ALL) NOPASSWD: ALL" "${'$'}SUDO_FILE" &&
                         grep -Fqx "%wheel ALL=(ALL:ALL) NOPASSWD: ALL" "${'$'}SUDO_FILE" &&
                         grep -Fqx "%sudo ALL=(ALL:ALL) NOPASSWD: ALL" "${'$'}SUDO_FILE"; then
                        :
                    else
                        continue
                    fi
                    HASH=${'$'}(awk -F: -v u="${'$'}SUDO_NAME" "\${'$'}1 == u { print \${'$'}2; exit }" /etc/shadow)
                    case "${'$'}HASH" in
                        ""|"!"|"!!"|"*"|!*) SUDO_RULE="NOPASSWD: ALL" ;;
                        *) SUDO_RULE="ALL" ;;
                    esac
                    printf "# RootTerm managed sudo policy\n%s ALL=(ALL:ALL) %s\n" "${'$'}SUDO_NAME" "${'$'}SUDO_RULE" > "${'$'}SUDO_FILE"
                    chmod 0440 "${'$'}SUDO_FILE"
                done
                visudo -c -q
            '
        """.trimIndent()
        val (sudoPolicyOk, sudoPolicyMessage) = runRootWithStatus(sudoPolicyScript)
        if (!sudoPolicyOk) {
            return@withContext false to sudoPolicyMessage.ifBlank {
                "Could not synchronize Debian sudo policy."
            }
        }
        val legacyServices = runRootOutput(
            "grep -E '^(apache2|mariadb|ssh|cron)$' '$AUTO_START_SERVICES_FILE' 2>/dev/null"
        ).lines().map { it.trim() }.filter { it in APP_MANAGED_SERVICES }.toSet()
        serviceAutostartDatabase.importLegacyServicesOnce(legacyServices)
        true to "Debian rootfs configured; kernel mounts are deferred to its private namespace."
    }

    suspend fun startSystemd(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!SYSTEMD_STARTUP_ENABLED) {
            return@withContext false to
                "Debian systemd is temporarily disabled while Android device compatibility is investigated."
        }
        if (ShellManager.findSuPath() == null) {
            return@withContext false to "Root access is required to start Debian systemd."
        }
        val (mounted, mountMessage) = ensureMountedAndConfigured()
        if (!mounted) return@withContext false to mountMessage

        if (!runRootQuiet("test -x $ROOTFS_DIR/usr/bin/unshare && test -x $ROOTFS_DIR/usr/bin/setpriv && test -x $ROOTFS_DIR/sbin/init && test -x $ROOTFS_DIR/usr/bin/systemctl")) {
            val installOutput = runRootOutput(
                """
                    POLICY_PATH='$ROOTFS_DIR/usr/sbin/policy-rc.d'
                    CREATED_POLICY=0
                    if [ ! -e "${'$'}POLICY_PATH" ]; then
                        printf '#!/bin/sh\nexit 101\n' > "${'$'}POLICY_PATH"
                        chmod 755 "${'$'}POLICY_PATH"
                        CREATED_POLICY=1
                    fi
                    cleanup_policy() {
                        if [ "${'$'}CREATED_POLICY" -eq 1 ]; then rm -f "${'$'}POLICY_PATH"; fi
                    }
                    trap cleanup_policy EXIT
                    trap 'exit 1' HUP INT TERM
                    chroot '$ROOTFS_DIR' /usr/bin/env -i HOME=/root DEBIAN_FRONTEND=noninteractive \
                        PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
                        /bin/sh -c 'apt-get update && apt-get install -y systemd systemd-sysv util-linux' 2>&1
                """.trimIndent()
            )
            if (!runRootQuiet("test -x $ROOTFS_DIR/usr/bin/unshare && test -x $ROOTFS_DIR/usr/bin/setpriv && test -x $ROOTFS_DIR/sbin/init && test -x $ROOTFS_DIR/usr/bin/systemctl")) {
                val details = installOutput.lines().filter { it.isNotBlank() }.takeLast(3).joinToString(" | ")
                return@withContext false to if (details.isBlank()) {
                    "Could not install Debian systemd. Check network connectivity and available storage."
                } else {
                    "Could not install Debian systemd: $details"
                }
            }
        }

        val pidFile = ShellManager.SYSTEMD_PID_FILE
        val startScript = """
            if [ -f '$pidFile' ]; then
                old_pid=${'$'}(cat '$pidFile' 2>/dev/null)
                if echo "${'$'}old_pid" | grep -Eq '^[0-9]+${'$'}' &&
                   [ -d "/proc/${'$'}old_pid" ] &&
                   [ "${'$'}(readlink "/proc/${'$'}old_pid/ns/pid" 2>/dev/null)" != "${'$'}(readlink /proc/1/ns/pid 2>/dev/null)" ] &&
                   [ -S "/proc/${'$'}old_pid/root/run/systemd/private" ]; then
                    cap_bnd=${'$'}(awk '/^CapBnd:/ {print ${'$'}2}' "/proc/${'$'}old_pid/status" 2>/dev/null)
                    cap_low=${'$'}(printf '%s\n' "${'$'}cap_bnd" | sed 's/.*\(........\)$/\1/')
                    if [ -n "${'$'}cap_low" ] && [ ${'$'}((0x${'$'}cap_low & 0x400000)) -eq 0 ]; then
                        exit 0
                    fi
                    kill -KILL "${'$'}old_pid" 2>/dev/null || true
                    for attempt in ${'$'}(seq 1 10); do
                        [ ! -S "/proc/${'$'}old_pid/root/run/systemd/private" ] && break
                        sleep 0.2
                    done
                    if [ -S "/proc/${'$'}old_pid/root/run/systemd/private" ]; then exit 1; fi
                fi
                rm -f '$pidFile'
            fi

            nohup chroot '$ROOTFS_DIR' /usr/bin/setpriv --bounding-set=-sys_boot \
                /usr/bin/unshare --mount --pid --uts --ipc --fork --mount-proc=/proc \
                /bin/sh -c '
                    PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
                    export PATH
                    mount --make-rprivate / || exit 1
                    mount -t tmpfs -o mode=755,nosuid,nodev tmpfs /run || exit 1
                    mount -t tmpfs -o mode=755,nosuid tmpfs /dev || exit 1
                    mkdir -p /run/lock /run/systemd /dev/pts /dev/shm || exit 1
                    mknod -m 666 /dev/null c 1 3 || exit 1
                    mknod -m 666 /dev/zero c 1 5 || exit 1
                    mknod -m 666 /dev/random c 1 8 || exit 1
                    mknod -m 666 /dev/urandom c 1 9 || exit 1
                    mknod -m 666 /dev/tty c 5 0 || exit 1
                    mknod -m 600 /dev/console c 5 1 || exit 1
                    mount -t devpts -o newinstance,mode=0620,ptmxmode=0666 devpts /dev/pts || exit 1
                    ln -sf pts/ptmx /dev/ptmx
                    ln -sf /proc/self/fd /dev/fd
                    ln -sf /proc/self/fd/0 /dev/stdin
                    ln -sf /proc/self/fd/1 /dev/stdout
                    ln -sf /proc/self/fd/2 /dev/stderr
                    mount -t tmpfs -o mode=1777,nosuid,nodev,size=64M tmpfs /dev/shm || exit 1
                    mount -t tmpfs -o mode=1777,nosuid,nodev,size=256M tmpfs /tmp || exit 1
                    mount -t sysfs -o ro,nosuid,nodev,noexec sysfs /sys || exit 1
                    mount --bind /proc/sys /proc/sys || exit 1
                    mount -o remount,bind,ro /proc/sys || exit 1
                    exec /sbin/init
                ' \
                </dev/null >'$ROOTFS_DIR/var/log/rootterm-systemd.log' 2>&1 &
            launcher_pid=${'$'}!
            child_pid=""
            for attempt in $(seq 1 30); do
                child_pid=${'$'}(cat "/proc/${'$'}launcher_pid/task/${'$'}launcher_pid/children" 2>/dev/null | awk '{print ${'$'}1}')
                if [ -n "${'$'}child_pid" ] && [ -S "/proc/${'$'}child_pid/root/run/systemd/private" ]; then
                    printf '%s\n' "${'$'}child_pid" > '$pidFile'
                    exit 0
                fi
                kill -0 "${'$'}launcher_pid" 2>/dev/null || break
                sleep 1
            done
            if [ -n "${'$'}child_pid" ]; then
                kill -TERM "${'$'}child_pid" 2>/dev/null || true
            fi
            rm -f '$pidFile'
            exit 1
        """.trimIndent()

        if (runRootQuiet(startScript)) {
            true to "Debian systemd started in an isolated PID and mount namespace."
        } else {
            val log = runRootOutput("tail -n 8 '$ROOTFS_DIR/var/log/rootterm-systemd.log' 2>/dev/null").trim()
            false to if (log.isBlank()) {
                "Could not start systemd. This device must support root, mount/PID namespaces and unshare."
            } else {
                "Could not start systemd: ${log.lines().takeLast(3).joinToString(" | ")}"
            }
        }
    }

    suspend fun stopSystemd(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val pidFile = ShellManager.SYSTEMD_PID_FILE
        val pid = runRootOutput("cat '$pidFile' 2>/dev/null").trim()
        if (!pid.matches(Regex("[0-9]+"))) {
            runRootQuiet("rm -f '$pidFile'")
            return@withContext true to "Debian systemd is already stopped."
        }
        if (!isSystemdRunning()) {
            runRootQuiet("rm -f '$pidFile'")
            return@withContext true to "Debian systemd is already stopped."
        }

        val (_, listOutput) = runSystemdCommand(
            listOf("list-units", "--type=service", "--state=running", "--no-legend", "--no-pager")
        )
        val runningUnits = listOutput.lines().mapNotNull { it.trim().split(Regex("\\s+")).firstOrNull() }
            .filter { it.endsWith(".service") }
        if (runningUnits.isNotEmpty()) {
            runSystemdCommand(listOf("--no-block", "stop") + runningUnits)
        }
        kotlinx.coroutines.delay(2_000)
        val stopped = runRootQuiet(
            """
                kill -KILL '$pid' 2>/dev/null || true
                for attempt in ${'$'}(seq 1 10); do
                    [ ! -S /proc/$pid/root/run/systemd/private ] && break
                    sleep 0.2
                done
                if [ -S /proc/$pid/root/run/systemd/private ]; then exit 1; fi
                rm -f '$pidFile'
            """.trimIndent()
        )
        if (stopped) true to "Debian services stopped and the systemd namespace was closed."
        else false to "Systemd shutdown command failed; check Debian's rootterm-systemd.log."
    }

    suspend fun isSystemdRunning(): Boolean = withContext(Dispatchers.IO) {
        val pid = runRootOutput("cat '${ShellManager.SYSTEMD_PID_FILE}' 2>/dev/null").trim()
        pid.matches(Regex("[0-9]+")) &&
                runRootQuiet(
                    """
                        [ -S /proc/$pid/root/run/systemd/private ] &&
                        [ "$(readlink /proc/$pid/ns/pid 2>/dev/null)" != "$(readlink /proc/1/ns/pid 2>/dev/null)" ] &&
                        cap_bnd=${'$'}(awk '/^CapBnd:/ {print ${'$'}2}' /proc/$pid/status 2>/dev/null) &&
                        cap_low=${'$'}(printf '%s\n' "${'$'}cap_bnd" | sed 's/.*\(........\)$/\1/') &&
                        [ -n "${'$'}cap_low" ] && [ ${'$'}((0x${'$'}cap_low & 0x400000)) -eq 0
                    """.trimIndent()
                )
    }

    suspend fun configureDebianIdentity(
        hostname: String,
        username: String,
        userPassword: String,
        rootPassword: String,
        defaultAsUser: Boolean
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val safeHost = hostname.trim().replace(Regex("[^a-zA-Z0-9-]"), "").ifEmpty { "scara-linux" }
        val safeUser = username.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "").ifEmpty { "scara" }
        val userPassB64 = Base64.encodeToString(userPassword.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val rootPassB64 = Base64.encodeToString(rootPassword.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val safeSqlUserPass = userPassword.replace("'", "''")
        val safeSqlRootPass = rootPassword.replace("'", "''")
        val defUserValue = if (defaultAsUser) safeUser else "root"
        val (mounted, msg) = ensureMountedAndConfigured()
        if (!mounted) return@withContext false to msg

        val d = '$'
        val script = """
            printf '%s\n' "$safeHost" > $ROOTFS_DIR/etc/hostname
            printf "127.0.0.1 localhost %s\n::1 localhost\n" "$safeHost" > $ROOTFS_DIR/etc/hosts
            hostname "$safeHost" 2>/dev/null || true

            chroot $ROOTFS_DIR /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /bin/bash << 'IDENTITY_EOF'
            if ! command -v sudo >/dev/null 2>&1; then
                apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq sudo >/dev/null 2>&1 || true
            fi

            groupadd -f wheel
            groupadd -f sudo
            groupadd -g 3003 -f aid_inet

            [ -f /usr/bin/sudo ] && chown 0:0 /usr/bin/sudo && chmod 4755 /usr/bin/sudo
            [ -f /bin/su ] && chown 0:0 /bin/su && chmod 4755 /bin/su
            [ -f /usr/bin/su ] && chown 0:0 /usr/bin/su && chmod 4755 /usr/bin/su
            [ -f /etc/shadow ] && chown 0:shadow /etc/shadow && chmod 640 /etc/shadow
            [ -f /etc/sudoers ] && chown 0:0 /etc/sudoers && chmod 0440 /etc/sudoers

            ROOT_PW=${d}(printf '%s' "$rootPassB64" | base64 -d)
            if [ -n "${d}ROOT_PW" ]; then
                printf 'root:%s\n' "${d}ROOT_PW" | chpasswd
            else
                passwd -l root
            fi

            DEF_SHELL="/bin/bash"
            [ -x /usr/bin/zsh ] && DEF_SHELL="/usr/bin/zsh"
            [ -x /bin/zsh ] && DEF_SHELL="/bin/zsh"

            if ! id "$safeUser" >/dev/null 2>&1; then
                useradd -m -s "${d}DEF_SHELL" -G sudo,wheel,aid_inet "$safeUser" 2>/dev/null || useradd -m -s "${d}DEF_SHELL" "$safeUser"
            else
                usermod -s "${d}DEF_SHELL" -aG sudo,wheel,aid_inet "$safeUser" 2>/dev/null || true
            fi

            USER_PW=${d}(printf '%s' "$userPassB64" | base64 -d)
            if [ -n "${d}USER_PW" ]; then
                printf '%s:%s\n' "$safeUser" "${d}USER_PW" | chpasswd
                SUDO_RULE="ALL"
            else
                passwd -l "$safeUser"
                SUDO_RULE="NOPASSWD: ALL"
            fi

            mkdir -p /etc/sudoers.d
            chown 0:0 /etc/sudoers.d
            chmod 0755 /etc/sudoers.d
            printf "# RootTerm managed sudo policy\n%s ALL=(ALL:ALL) %s\n" "$safeUser" "${d}SUDO_RULE" > /etc/sudoers.d/$safeUser
            chown 0:0 /etc/sudoers.d/$safeUser
            chmod 0440 /etc/sudoers.d/$safeUser
            rm -f /etc/sudoers.d/zz-rootterm
            for SUDO_FILE in /etc/sudoers.d/*; do
                [ -f "${d}SUDO_FILE" ] || continue
                SUDO_NAME=${d}{SUDO_FILE##*/}
                [ "${d}SUDO_NAME" = "$safeUser" ] && continue
                if grep -Fqx "${d}SUDO_NAME ALL=(ALL:ALL) NOPASSWD: ALL" "${d}SUDO_FILE" &&
                   grep -Fqx '%wheel ALL=(ALL:ALL) NOPASSWD: ALL' "${d}SUDO_FILE" &&
                   grep -Fqx '%sudo ALL=(ALL:ALL) NOPASSWD: ALL' "${d}SUDO_FILE"; then
                    HASH=${d}(awk -F: -v u="${d}SUDO_NAME" '$1 == u { print $2; exit }' /etc/shadow)
                    case "${d}HASH" in
                        ''|'!'|'!!'|'*'|!*) SUDO_RULE="NOPASSWD: ALL" ;;
                        *) SUDO_RULE="ALL" ;;
                    esac
                    printf '# RootTerm managed sudo policy\n%s ALL=(ALL:ALL) %s\n' "${d}SUDO_NAME" "${d}SUDO_RULE" > "${d}SUDO_FILE"
                    chmod 0440 "${d}SUDO_FILE"
                fi
            done
            visudo -c -q || { echo "Invalid sudoers configuration"; exit 1; }
            if [ -n "${d}USER_PW" ]; then
                printf '%s\n' "${d}USER_PW" | su - "$safeUser" -s /bin/sh -c 'sudo -S -p "" -v && sudo -K' ||
                    { echo "Password-authenticated sudo check failed"; exit 1; }
            else
                su - "$safeUser" -s /bin/sh -c 'sudo -n true' ||
                    { echo "Passwordless sudo check failed"; exit 1; }
            fi

            cp -n /root/.bashrc /home/$safeUser/.bashrc 2>/dev/null || true
            if [ -d /root/.oh-my-zsh ] && [ ! -d /home/$safeUser/.oh-my-zsh ]; then
                cp -a /root/.oh-my-zsh /home/$safeUser/.oh-my-zsh 2>/dev/null || true
            fi
            if [ -f /root/.zshrc ]; then
                cp /root/.zshrc /home/$safeUser/.zshrc 2>/dev/null || true
                sed -i "s|/root/.oh-my-zsh|/home/$safeUser/.oh-my-zsh|g" /home/$safeUser/.zshrc 2>/dev/null || true
            fi
            chown -R $safeUser:$safeUser /home/$safeUser 2>/dev/null || true

            if [ -n '$userPassB64' ] && [ -n '$rootPassB64' ] && command -v mariadb >/dev/null 2>&1; then
                /usr/sbin/service mariadb start >/dev/null 2>&1 || true
                mariadb << 'SQL_EOF' >/dev/null 2>&1 || true
SET PASSWORD FOR 'root'@'localhost' = PASSWORD('$safeSqlRootPass');
CREATE USER IF NOT EXISTS 'root'@'127.0.0.1' IDENTIFIED BY '$safeSqlRootPass';
GRANT ALL PRIVILEGES ON *.* TO 'root'@'127.0.0.1' WITH GRANT OPTION;
CREATE USER IF NOT EXISTS 'root'@'%' IDENTIFIED BY '$safeSqlRootPass';
GRANT ALL PRIVILEGES ON *.* TO 'root'@'%' WITH GRANT OPTION;
CREATE USER IF NOT EXISTS '$safeUser'@'localhost' IDENTIFIED BY '$safeSqlUserPass';
SET PASSWORD FOR '$safeUser'@'localhost' = PASSWORD('$safeSqlUserPass');
CREATE USER IF NOT EXISTS '$safeUser'@'127.0.0.1' IDENTIFIED BY '$safeSqlUserPass';
SET PASSWORD FOR '$safeUser'@'127.0.0.1' = PASSWORD('$safeSqlUserPass');
GRANT ALL PRIVILEGES ON *.* TO '$safeUser'@'localhost' WITH GRANT OPTION;
GRANT ALL PRIVILEGES ON *.* TO '$safeUser'@'127.0.0.1' WITH GRANT OPTION;
FLUSH PRIVILEGES;
SQL_EOF
            fi
IDENTITY_EOF
            RC=${d}?
            if [ "${d}RC" -eq 0 ]; then
                printf '%s\n' "$defUserValue" > $ROOTFS_DIR/etc/rootterm_default_user
                touch $ROOTFS_DIR/etc/rootterm_configured_v3
            fi
            exit ${d}RC
        """.trimIndent()

        val (ok, out) = runRootWithStatus(script)
        val errTail = out.lines().filter { it.isNotBlank() }.takeLast(2).joinToString(" | ")
        ok to if (ok) {
            "Debian identity configured ($defUserValue@$safeHost)"
        } else {
            if (errTail.isNotBlank()) "Failed: $errTail" else "Failed to configure Debian identity"
        }
    }

    suspend fun launchDedicatedAppWindow(
        appName: String,
        execCmd: String,
        desktopPath: String,
        initWidth: Int = 840,
        initHeight: Int = 1680
    ): Pair<ActiveLinuxWindow?, String> = withContext(Dispatchers.IO) {
        if (!isGuiInstalled()) {
            return@withContext null to "X11 GUI runtime is not installed. Run 'setup-gui' first."
        }
        val (mounted, mMsg) = ensureMountedAndConfigured()
        if (!mounted) return@withContext null to mMsg

        LinuxWindowRegistry.findByDesktopPath(desktopPath)?.let { existing ->
            val stillAlive = runRootQuiet("grep -qi ':${Integer.toHexString(existing.port).uppercase()} ' /proc/net/tcp /proc/net/tcp6 2>/dev/null")
            if (stillAlive) {
                return@withContext existing to "Focused"
            } else {
                LinuxWindowRegistry.unregisterWindow(existing.displayNum)
            }
        }

        val usedDisplays = LinuxWindowRegistry.activeWindows.value.map { it.displayNum }.toSet()
        var displayNum = (1..10).firstOrNull { n ->
            n !in usedDisplays && !runRootQuiet("grep -qi ':${Integer.toHexString(5900 + n).uppercase()} ' /proc/net/tcp /proc/net/tcp6 2>/dev/null")
        } ?: 1

        val d = '$'
        val rawConfiguredUser = runRootOutput("cat $ROOTFS_DIR/etc/rootterm_default_user 2>/dev/null").trim()
        val allUsers = runRootOutput("chroot $ROOTFS_DIR /usr/bin/awk -F: '${d}3>=1000 && ${d}3<60000{print ${d}1}' /etc/passwd 2>/dev/null").lines().map { it.trim() }.filter { it.isNotEmpty() }

        val guiUser = when {
            rawConfiguredUser.isNotEmpty() && rawConfiguredUser != "root" && allUsers.contains(rawConfiguredUser) -> rawConfiguredUser
            allUsers.isNotEmpty() -> allUsers.first()
            else -> "root"
        }

        val guiHome = if (guiUser == "root") "/root" else "/home/$guiUser"
        val vncPort = 5900 + displayNum
        val hexPort = Integer.toHexString(vncPort).uppercase()
        val safeCmd = adjustRootGuiFlags(execCmd, displayNum, guiHome)
        val w = (initWidth / 2) * 2
        val h = (initHeight / 2) * 2

        val startScript = """
            mkdir -p $ROOTFS_DIR$guiHome/.config/openbox $ROOTFS_DIR/tmp/.X11-unix $ROOTFS_DIR/usr/local/lib/rootterm
            chmod 1777 $ROOTFS_DIR/tmp $ROOTFS_DIR/tmp/.X11-unix $ROOTFS_DIR/dev/shm 2>/dev/null || true
            rm -f $ROOTFS_DIR/tmp/.X${displayNum}-lock $ROOTFS_DIR/tmp/.X11-unix/X${displayNum} \
                  $ROOTFS_DIR/tmp/xvnc_${displayNum}.log $ROOTFS_DIR/tmp/openbox_${displayNum}.log $ROOTFS_DIR/tmp/gui_${displayNum}.log

            if [ -f $ROOTFS_DIR/etc/xdg/openbox/rc.xml ]; then
                if [ ! -f $ROOTFS_DIR$guiHome/.config/openbox/rc-app.xml ] || ! grep -q '<application type="dialog"><decor>no</decor>' $ROOTFS_DIR$guiHome/.config/openbox/rc-app.xml; then
                    cp $ROOTFS_DIR/etc/xdg/openbox/rc.xml $ROOTFS_DIR$guiHome/.config/openbox/rc-app.xml
                    sed -i 's|<drawContents>yes</drawContents>|<drawContents>no</drawContents>|g; s|<animateIconify>yes</animateIconify>|<animateIconify>no</animateIconify>|g; s|<number>[0-9]*</number>|<number>1</number>|g; s|</applications>|  <application class="*"><decor>no</decor><maximized>yes</maximized></application>\n  <application type="dialog"><decor>no</decor><maximized>yes</maximized><position force="yes"><x>center</x><y>center</y></position></application>\n</applications>|g' $ROOTFS_DIR$guiHome/.config/openbox/rc-app.xml
                fi
            fi

            if [ "$guiUser" != "root" ]; then
                chroot $ROOTFS_DIR /usr/bin/env PATH=/usr/sbin:/usr/bin:/sbin:/bin /bin/sh -c '
                    usermod -aG aid_inet,audio,video "$guiUser" 2>/dev/null || true
                    grep -q "^wireshark:" /etc/group && usermod -aG wireshark "$guiUser" 2>/dev/null || true
                    chown -R "$guiUser:$guiUser" "$guiHome" 2>/dev/null || true
                ' >/dev/null 2>&1
            fi

            cat << 'APP_WM_EOF' > $ROOTFS_DIR/usr/local/lib/rootterm/start_app_${displayNum}.sh
#!/bin/bash
export HOME="$guiHome"
export USER="$guiUser"
export LOGNAME="$guiUser"
export DISPLAY=:$displayNum
export MOZ_FAKE_NO_SANDBOX=1
export XDG_RUNTIME_DIR="/tmp"
export PATH="/usr/local/bin:/usr/bin:/bin:/usr/local/games:/usr/games"

cd "$guiHome" || cd /tmp

nohup Xtigervnc :$displayNum -SecurityTypes None -AlwaysShared -geometry ${w}x${h} -depth 24 -dpi 104 </dev/null >/tmp/xvnc_${displayNum}.log 2>&1 &
for i in 1 2 3 4 5 6 7 8 9 10; do
    grep -qi ":$hexPort " /proc/net/tcp /proc/net/tcp6 2>/dev/null && break
    sleep 0.2
done

nohup dbus-launch --exit-with-session openbox --config-file "$guiHome/.config/openbox/rc-app.xml" </dev/null >/tmp/openbox_${displayNum}.log 2>&1 &
sleep 0.3

nohup $safeCmd </dev/null >/tmp/gui_${displayNum}.log 2>&1 &
APP_WM_EOF

            chmod 755 $ROOTFS_DIR/usr/local/lib/rootterm/start_app_${displayNum}.sh
            chown "$guiUser:$guiUser" $ROOTFS_DIR/usr/local/lib/rootterm/start_app_${displayNum}.sh 2>/dev/null || true

            if [ "$guiUser" = "root" ]; then
                chroot $ROOTFS_DIR /usr/bin/unshare --mount --fork /bin/sh -c '
                    PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
                    export PATH
                    mount --make-rprivate / || exit 1
                    mount -t proc -o nosuid,nodev,noexec proc /proc || exit 1
                    mount -t tmpfs -o mode=755,nosuid tmpfs /dev || exit 1
                    mkdir -p /dev/pts /dev/shm || exit 1
                    mknod -m 666 /dev/null c 1 3 || exit 1
                    mknod -m 666 /dev/zero c 1 5 || exit 1
                    mknod -m 666 /dev/random c 1 8 || exit 1
                    mknod -m 666 /dev/urandom c 1 9 || exit 1
                    mount -t devpts -o newinstance,mode=0620,ptmxmode=0666 devpts /dev/pts || exit 1
                    ln -sf pts/ptmx /dev/ptmx
                    mount -t tmpfs -o mode=1777,nosuid,nodev,size=32M tmpfs /dev/shm || exit 1
                    mount -t sysfs -o ro,nosuid,nodev,noexec sysfs /sys || exit 1
                    mount --bind /proc/sys /proc/sys || exit 1
                    mount -o remount,bind,ro /proc/sys || exit 1
                    mount -t tmpfs -o mode=1777,nosuid,nodev,size=128M tmpfs /tmp || exit 1
                    exec /usr/bin/setpriv --bounding-set=-sys_boot,-sys_admin \
                        /usr/bin/env -i HOME=/root USER=root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
                        /bin/bash /usr/local/lib/rootterm/start_app_${displayNum}.sh
                ' </dev/null >/dev/null 2>&1
            else
                chroot $ROOTFS_DIR /usr/bin/unshare --mount --fork /bin/sh -c '
                    PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
                    export PATH
                    mount --make-rprivate / || exit 1
                    mount -t proc -o nosuid,nodev,noexec proc /proc || exit 1
                    mount -t tmpfs -o mode=755,nosuid tmpfs /dev || exit 1
                    mkdir -p /dev/pts /dev/shm || exit 1
                    mknod -m 666 /dev/null c 1 3 || exit 1
                    mknod -m 666 /dev/zero c 1 5 || exit 1
                    mknod -m 666 /dev/random c 1 8 || exit 1
                    mknod -m 666 /dev/urandom c 1 9 || exit 1
                    mount -t devpts -o newinstance,mode=0620,ptmxmode=0666 devpts /dev/pts || exit 1
                    ln -sf pts/ptmx /dev/ptmx
                    mount -t tmpfs -o mode=1777,nosuid,nodev,size=32M tmpfs /dev/shm || exit 1
                    mount -t sysfs -o ro,nosuid,nodev,noexec sysfs /sys || exit 1
                    mount --bind /proc/sys /proc/sys || exit 1
                    mount -o remount,bind,ro /proc/sys || exit 1
                    mount -t tmpfs -o mode=1777,nosuid,nodev,size=128M tmpfs /tmp || exit 1
                    exec /usr/bin/setpriv --bounding-set=-sys_boot,-sys_admin \
                        /usr/bin/env -i HOME="$guiHome" USER="$guiUser" PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
                        su -l "$guiUser" -s /bin/bash /usr/local/lib/rootterm/start_app_${displayNum}.sh
                ' </dev/null >/dev/null 2>&1
            fi
        """.trimIndent()

        runRootQuiet(startScript)
        val isUp = runRootQuiet("grep -qi ':$hexPort ' /proc/net/tcp /proc/net/tcp6 2>/dev/null")
        if (isUp) {
            val win = ActiveLinuxWindow(
                displayNum = displayNum,
                port = vncPort,
                name = appName,
                execCommand = safeCmd,
                desktopPath = desktopPath
            )
            LinuxWindowRegistry.registerWindow(win)
            win to "OK"
        } else {
            val errLog = runRootOutput("cat $ROOTFS_DIR/tmp/xvnc_${displayNum}.log 2>/dev/null").trim()
            null to (errLog.ifBlank { "Failed to start Xtigervnc on display :$displayNum" })
        }
    }

    suspend fun resizeDisplay(displayNum: Int, width: Int, height: Int): Boolean = withContext(Dispatchers.IO) {
        val w = (width / 2) * 2
        val h = (height / 2) * 2
        val modeName = "m_${w}x${h}"
        val d = '$'
        val resizeScript = """
            chroot $ROOTFS_DIR /usr/bin/env -i DISPLAY=:$displayNum PATH=/usr/local/bin:/usr/bin:/bin /bin/bash -c '
                OUT=${d}(xrandr | awk "/ connected/{print ${d}1; exit}")
                [ -z "${d}OUT" ] && OUT="VNC-0"
                xrandr --newmode $modeName 60 $w ${w + 8} ${w + 16} ${w + 24} $h ${h + 1} ${h + 3} ${h + 6} 2>/dev/null || true
                xrandr --addmode "${d}OUT" $modeName 2>/dev/null || true
                xrandr --output "${d}OUT" --mode $modeName
            ' </dev/null >/dev/null 2>&1
        """.trimIndent()
        runRootQuiet(resizeScript)
    }

    suspend fun stopDisplay(displayNum: Int): Boolean = withContext(Dispatchers.IO) {
        LinuxWindowRegistry.unregisterWindow(displayNum)
        runRootQuiet(
            """
            chroot $ROOTFS_DIR /bin/sh -c '
                pkill -f "Xtigervnc :$displayNum " >/dev/null 2>&1
                rm -f /tmp/.X${displayNum}-lock /tmp/.X11-unix/X${displayNum}
            ' >/dev/null 2>&1
            """.trimIndent()
        )
    }

    suspend fun stopAllDisplays(): Boolean = withContext(Dispatchers.IO) {
        LinuxWindowRegistry.clearAll()
        runRootQuiet(
            """
            chroot $ROOTFS_DIR /bin/sh -c '
                pkill -f "Xtigervnc :" >/dev/null 2>&1 || true
                rm -f /tmp/.X*-lock /tmp/.X11-unix/X*
            ' >/dev/null 2>&1
            """.trimIndent()
        )
    }

    suspend fun setPerformanceBoost(enabled: Boolean, displayNum: Int? = null) = withContext(Dispatchers.IO) {
        val d = '$'
        if (enabled) {
            val dispClause = if (displayNum != null) {
                """
                for pid in ${d}(pgrep -f "Xtigervnc :$displayNum "); do
                    renice -n -10 "${d}pid" >/dev/null 2>&1 || true
                done
                """.trimIndent()
            } else ""
            runRootQuiet(
                """
                cmd power set-fixed-performance-mode-enabled true >/dev/null 2>&1 || true
                for pid in ${d}(pidof com.rootterm.launcher); do
                    renice -n -10 "${d}pid" >/dev/null 2>&1 || true
                done
                $dispClause
                """.trimIndent()
            )
        } else {
            runRootQuiet("cmd power set-fixed-performance-mode-enabled false >/dev/null 2>&1 || true")
        }
    }

    private fun adjustRootGuiFlags(execCmd: String, displayNum: Int, guiHome: String): String {
        val lower = execCmd.lowercase()
        val needsNoSandbox = listOf("code", "vscode", "chromium", "chrome", "electron", "brave", "discord")
        return if (needsNoSandbox.any { lower.contains(it) } && !lower.contains("--no-sandbox")) {
            "$execCmd --no-sandbox --disable-dev-shm-usage --user-data-dir=$guiHome/.gui-profile-$displayNum"
        } else {
            execCmd
        }
    }

    suspend fun installDebianTrixie(
        localTarPath: String? = null,
        onProgress: (String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val arch = runRootOutput("uname -m").trim()
        if (arch != "aarch64" && arch != "arm64") {
            onProgress("[ERROR] Unsupported architecture: $arch. Only arm64/aarch64 is supported.")
            return@withContext false
        }

        val tarFile: File
        var deleteAfter = false

        if (!localTarPath.isNullOrBlank()) {
            tarFile = File(localTarPath)
            if (!tarFile.exists()) {
                onProgress("[ERROR] Local rootfs archive not found: $localTarPath")
                return@withContext false
            }
        } else {
            tarFile = File(context.cacheDir, "debian-trixie-arm64.tar.xz")
            deleteAfter = true
            onProgress("[INFO] Downloading Debian Trixie ARM64 rootfs (~34 MB)...")
            val downloaded = downloadFile(TRIXIE_ARM64_URL, tarFile) { pct ->
                onProgress("[INFO] Download progress: $pct%")
            }
            if (!downloaded) {
                onProgress("[ERROR] Failed to download rootfs archive. Check network connectivity.")
                return@withContext false
            }
        }

        onProgress("[INFO] Extracting rootfs to $ROOTFS_DIR...")
        val busybox = listOf(
            "/data/adb/magisk/busybox", "/data/adb/ksu/bin/busybox",
            "/data/adb/ap/bin/busybox", "/system/xbin/busybox", "/system/bin/busybox"
        ).firstOrNull { File(it).exists() } ?: "busybox"
        val tmpDir = "${ROOTFS_DIR}_tmp"
        val d = '$'

        val extractScript = """
            rm -rf $ROOTFS_DIR $tmpDir
            mkdir -p $tmpDir
            if command -v $busybox >/dev/null 2>&1 || [ -x "$busybox" ]; then
                $busybox unxz -c "${tarFile.absolutePath}" | $busybox tar -xf - -C $tmpDir
            else
                tar -xJf "${tarFile.absolutePath}" -C $tmpDir
            fi
            if [ -d "$tmpDir/usr" ]; then
                mv $tmpDir $ROOTFS_DIR
            else
                SUBDIR=${d}(find $tmpDir -mindepth 1 -maxdepth 1 -type d | head -n 1)
                if [ -n "${d}SUBDIR" ] && [ -d "${d}SUBDIR/usr" ]; then
                    mv "${d}SUBDIR" $ROOTFS_DIR
                    rm -rf $tmpDir
                fi
            fi
        """.trimIndent()

        val extractOk = runRootQuiet(extractScript)
        if (deleteAfter) tarFile.delete()

        if (!extractOk || !isInstalled()) {
            onProgress("[ERROR] Extraction failed. Verify root busybox/xz availability.")
            return@withContext false
        }

        val (mountOk, msg) = ensureMountedAndConfigured()
        onProgress(if (mountOk) "[OK] Debian Trixie installed successfully." else "[ERROR] $msg")
        mountOk
    }

    suspend fun getDebianIdentityInfo(): DebianIdentityInfo = withContext(Dispatchers.IO) {
        if (!isInstalled()) return@withContext DebianIdentityInfo()
        val d = '$'
        val script = """
            HOST=${d}(cat $ROOTFS_DIR/etc/hostname 2>/dev/null | tr -d '\r\n')
            [ -z "${d}HOST" ] && HOST="scara-linux"
            DEF_U=${d}(cat $ROOTFS_DIR/etc/rootterm_default_user 2>/dev/null | tr -d '\r\n')
            [ -z "${d}DEF_U" ] && DEF_U="root"
            USERS=${d}(awk -F: '${d}3>=1000 && ${d}3<60000{print ${d}1}' $ROOTFS_DIR/etc/passwd 2>/dev/null | tr '\n' ',')
            echo "${d}HOST|${d}DEF_U|${d}USERS"
        """.trimIndent()
        val line = runRootOutput(script).lines().lastOrNull { it.contains("|") }?.trim().orEmpty()
        val parts = line.split("|")
        if (parts.size >= 3) {
            val enabledServices = serviceAutostartDatabase.getEnabledServices().toList()
            DebianIdentityInfo(
                hostname = parts[0].ifBlank { "scara-linux" },
                defaultUser = parts[1].ifBlank { "root" },
                users = parts[2].split(",").map { it.trim() }.filter { it.isNotEmpty() },
                enabledServices = enabledServices,
                runningServices = listOf("apache2", "mariadb", "ssh", "cron")
                    .filter { isAppManagedServiceRunning(it) }
            )
        } else {
            DebianIdentityInfo()
        }
    }

    suspend fun addDebianUser(
        username: String,
        password: String,
        setAsDefault: Boolean
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val safeUser = username.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "")
        if (safeUser.isEmpty() || safeUser == "root" || !safeUser[0].isLetter()) {
            return@withContext false to "Invalid username (must start with a-z, use a-z0-9_-)"
        }
        val (mounted, msg) = ensureMountedAndConfigured()
        if (!mounted) return@withContext false to msg

        val passB64 = Base64.encodeToString(password.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val d = '$'
        val script = """
            chroot $ROOTFS_DIR /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /bin/bash << 'ADDUSER_EOF'
            if id "$safeUser" >/dev/null 2>&1; then
                echo "User $safeUser already exists"
                exit 2
            fi
            groupadd -f wheel
            groupadd -f sudo
            groupadd -g 3003 -f aid_inet
            [ -f /usr/bin/sudo ] && chown 0:0 /usr/bin/sudo && chmod 4755 /usr/bin/sudo
            DEF_SHELL="/bin/bash"
            [ -x /usr/bin/zsh ] && DEF_SHELL="/usr/bin/zsh"
            [ -x /bin/zsh ] && DEF_SHELL="/bin/zsh"
            useradd -m -s "${d}DEF_SHELL" -G sudo,wheel,aid_inet "$safeUser" || useradd -m -s "${d}DEF_SHELL" "$safeUser"
            USER_PW=${d}(printf '%s' "$passB64" | base64 -d)
            if [ -n "${d}USER_PW" ]; then
                printf '%s:%s\n' "$safeUser" "${d}USER_PW" | chpasswd
                SUDO_RULE="ALL"
            else
                passwd -l "$safeUser"
                SUDO_RULE="NOPASSWD: ALL"
            fi
            mkdir -p /etc/sudoers.d
            chown 0:0 /etc/sudoers.d
            chmod 0755 /etc/sudoers.d
            printf "# RootTerm managed sudo policy\n%s ALL=(ALL:ALL) %s\n" "$safeUser" "${d}SUDO_RULE" > /etc/sudoers.d/$safeUser
            chown 0:0 /etc/sudoers.d/$safeUser
            chmod 0440 /etc/sudoers.d/$safeUser
            rm -f /etc/sudoers.d/zz-rootterm
            for SUDO_FILE in /etc/sudoers.d/*; do
                [ -f "${d}SUDO_FILE" ] || continue
                SUDO_NAME=${d}{SUDO_FILE##*/}
                [ "${d}SUDO_NAME" = "$safeUser" ] && continue
                if grep -Fqx "${d}SUDO_NAME ALL=(ALL:ALL) NOPASSWD: ALL" "${d}SUDO_FILE" &&
                   grep -Fqx '%wheel ALL=(ALL:ALL) NOPASSWD: ALL' "${d}SUDO_FILE" &&
                   grep -Fqx '%sudo ALL=(ALL:ALL) NOPASSWD: ALL' "${d}SUDO_FILE"; then
                    HASH=${d}(awk -F: -v u="${d}SUDO_NAME" '$1 == u { print $2; exit }' /etc/shadow)
                    case "${d}HASH" in
                        ''|'!'|'!!'|'*'|!*) SUDO_RULE="NOPASSWD: ALL" ;;
                        *) SUDO_RULE="ALL" ;;
                    esac
                    printf '# RootTerm managed sudo policy\n%s ALL=(ALL:ALL) %s\n' "${d}SUDO_NAME" "${d}SUDO_RULE" > "${d}SUDO_FILE"
                    chmod 0440 "${d}SUDO_FILE"
                fi
            done
            visudo -c -q || { echo "Invalid sudoers configuration"; exit 1; }
            if [ -n "${d}USER_PW" ]; then
                printf '%s\n' "${d}USER_PW" | su - "$safeUser" -s /bin/sh -c 'sudo -S -p "" -v && sudo -K' ||
                    { echo "Password-authenticated sudo check failed"; exit 1; }
            else
                su - "$safeUser" -s /bin/sh -c 'sudo -n true' ||
                    { echo "Passwordless sudo check failed"; exit 1; }
            fi
            cp -n /root/.bashrc /home/$safeUser/.bashrc 2>/dev/null || true
            if [ -d /root/.oh-my-zsh ] && [ ! -d /home/$safeUser/.oh-my-zsh ]; then
                cp -a /root/.oh-my-zsh /home/$safeUser/.oh-my-zsh 2>/dev/null || true
            fi
            if [ -f /root/.zshrc ]; then
                cp /root/.zshrc /home/$safeUser/.zshrc 2>/dev/null || true
                sed -i "s|/root/.oh-my-zsh|/home/$safeUser/.oh-my-zsh|g" /home/$safeUser/.zshrc 2>/dev/null || true
            fi
            chown -R $safeUser:$safeUser /home/$safeUser 2>/dev/null || true
ADDUSER_EOF
        """.trimIndent()
        val (ok, out) = runRootWithStatus(script)
        if (ok && setAsDefault) {
            runRootQuiet("printf '%s\\n' '$safeUser' > $ROOTFS_DIR/etc/rootterm_default_user")
        }
        val errTail = out.lines().filter { it.isNotBlank() }.takeLast(2).joinToString(" | ")
        ok to if (ok) "User '$safeUser' added" else errTail.ifBlank { "Failed to add user '$safeUser'" }
    }

    suspend fun renameDebianUser(
        oldUsername: String,
        newUsername: String
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val oldSafe = oldUsername.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "")
        val newSafe = newUsername.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "")
        if (oldSafe.isEmpty() || oldSafe == "root") {
            return@withContext false to "Cannot rename root or empty user"
        }
        if (newSafe.isEmpty() || newSafe == "root" || !newSafe[0].isLetter()) {
            return@withContext false to "Invalid new username (must start with a-z, use a-z0-9_-)"
        }
        if (oldSafe == newSafe) return@withContext false to "Username is unchanged"

        val (mounted, msg) = ensureMountedAndConfigured()
        if (!mounted) return@withContext false to msg

        val d = '$'
        val script = """
            chroot $ROOTFS_DIR /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /bin/bash -c '
                id "$oldSafe" >/dev/null 2>&1 || { echo "User $oldSafe not found"; exit 1; }
                id "$newSafe" >/dev/null 2>&1 && { echo "User $newSafe already exists"; exit 1; }
                pkill -u "$oldSafe" >/dev/null 2>&1 || true
                sleep 0.2
                usermod -l "$newSafe" -d "/home/$newSafe" -m "$oldSafe" || exit 1
                if getent group "$oldSafe" >/dev/null 2>&1; then
                    groupmod -n "$newSafe" "$oldSafe" >/dev/null 2>&1 || true
                fi
                if [ -f "/etc/sudoers.d/$oldSafe" ]; then
                    mv -f "/etc/sudoers.d/$oldSafe" "/etc/sudoers.d/$newSafe"
                    sed -i "s/^$oldSafe /$newSafe /g" "/etc/sudoers.d/$newSafe"
                    chmod 0440 "/etc/sudoers.d/$newSafe"
                fi
                if [ -f "/home/$newSafe/.zshrc" ]; then
                    sed -i "s|/home/$oldSafe|/home/$newSafe|g" "/home/$newSafe/.zshrc" 2>/dev/null || true
                fi
                chown -R "$newSafe:$newSafe" "/home/$newSafe" 2>/dev/null || true
                CUR_DEF=${d}(cat /etc/rootterm_default_user 2>/dev/null | tr -d "\r\n")
                if [ "${d}CUR_DEF" = "$oldSafe" ]; then
                    printf "%s\n" "$newSafe" > /etc/rootterm_default_user
                fi
            ' 2>&1
        """.trimIndent()
        val out = runRootOutput(script).trim()
        val ok = runRootQuiet("chroot $ROOTFS_DIR id '$newSafe' >/dev/null 2>&1")
        ok to if (ok) "Renamed user '$oldSafe' → '$newSafe'" else out.ifBlank { "Failed to rename user (ensure no processes locked)" }
    }

    suspend fun setDefaultDebianUser(username: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val safe = username.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "")
        if (safe.isEmpty()) return@withContext false to "Invalid username"
        if (!isInstalled()) return@withContext false to "Debian is not installed"
        val ok = runRootQuiet("chroot $ROOTFS_DIR id '$safe' >/dev/null 2>&1 && printf '%s\\n' '$safe' > $ROOTFS_DIR/etc/rootterm_default_user")
        ok to if (ok) "Default terminal user set to '$safe'" else "User '$safe' does not exist"
    }

    suspend fun toggleDebianService(serviceName: String, action: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val requestedService = serviceName.trim().replace(Regex("[^a-zA-Z0-9._@-]"), "")
        val safeSvc = requestedService.removeSuffix(".service").let {
            if (it == "sshd") "ssh" else it
        }
        val safeAct = when (action) {
            "start", "stop", "restart", "enable", "disable" -> action
            else -> return@withContext false to "Unsupported action"
        }
        if (safeSvc !in APP_MANAGED_SERVICES) {
            val reason = when (safeSvc.lowercase()) {
                "snapd" -> "Snapd needs a compatible systemd/cgroup environment; it is not enabled in the Android-safe service manager."
                "apparmor" -> "AppArmor requires kernel support and cannot be enabled from this Debian chroot."
                "networkmanager", "network-manager" ->
                    "Android manages host networking; NetworkManager inside this chroot cannot manage Android Wi-Fi."
                "wpa_supplicant" ->
                    "Android manages Wi-Fi authentication; running wpa_supplicant inside this chroot may conflict with the host."
                else -> "Supported services: Apache, MariaDB, SSH, and cron."
            }
            return@withContext false to reason
        }
        if (!isInstalled()) return@withContext false to "Debian is not installed."

        val (prepared, message) = ensureMountedAndConfigured()
        if (!prepared) return@withContext false to message
        if (!runRootQuiet("test -x '$ROOTFS_DIR/etc/init.d/$safeSvc'")) {
            return@withContext false to "Service $safeSvc is not installed."
        }
        if (safeAct == "enable" || safeAct == "disable") {
            val enabled = safeAct == "enable"
            if (enabled && safeSvc == "apache2" &&
                runRootQuiet("test -x '$ROOTFS_DIR/etc/init.d/mariadb'")
            ) {
                serviceAutostartDatabase.setEnabled("mariadb", true)
            }
            serviceAutostartDatabase.setEnabled(safeSvc, enabled)
            return@withContext true to if (enabled) {
                "$safeSvc will start when the launcher opens."
            } else {
                "$safeSvc will not start automatically."
            }
        }
        val (ok, output) = runRootWithStatus(
            "chroot '$ROOTFS_DIR' /usr/local/sbin/rootterm-service '$safeAct' '$safeSvc' 2>&1"
        )
        ok to output.ifBlank {
            "$safeSvc: $safeAct ${if (ok) "completed" else "failed"}."
        }
    }

    suspend fun handleSystemctlAutostartRequest(
        action: String,
        serviceName: String?
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        if (action == "enable" || action == "disable") {
            val service = serviceName ?: return@withContext 2 to "A service name is required."
            val (ok, message) = toggleDebianService(service, action)
            return@withContext (if (ok) 0 else 1) to message
        }

        val (prepared, message) = ensureMountedAndConfigured()
        if (!prepared) return@withContext 1 to message

        when (action) {
            "is-enabled" -> {
                val service = serviceName?.removeSuffix(".service")
                    ?.let { if (it == "sshd") "ssh" else it }
                    ?: return@withContext 2 to "A service name is required."
                if (service !in APP_MANAGED_SERVICES) {
                    return@withContext 2 to "Unsupported service: $service"
                }
                if (!runRootQuiet("test -x '$ROOTFS_DIR/etc/init.d/$service'")) {
                    return@withContext 1 to "$service.service is not installed."
                }
                val enabled = serviceAutostartDatabase.isEnabled(service)
                (if (enabled) 0 else 1) to if (enabled) "enabled" else "disabled"
            }
            "list-unit-files" -> {
                val installed = listOf("mariadb", "apache2", "ssh", "cron")
                    .filter { runRootQuiet("test -x '$ROOTFS_DIR/etc/init.d/$it'") }
                val output = installed.joinToString("\n") { service ->
                    val state = if (serviceAutostartDatabase.isEnabled(service)) "enabled" else "disabled"
                    "%-24s%s".format("$service.service", state)
                }
                0 to output
            }
            else -> 2 to "Unsupported autostart request: $action"
        }
    }

    suspend fun startConfiguredAppServices(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!isInstalled()) return@withContext false to "Debian is not installed."
        val (prepared, prepareMessage) = ensureMountedAndConfigured()
        if (!prepared) return@withContext false to prepareMessage
        val configuredSet = serviceAutostartDatabase.getEnabledServices()
        val configured = listOf("mariadb", "apache2", "ssh", "cron").filter { it in configuredSet }
        val failures = configured.mapNotNull { service ->
            val (ok, message) = runAppManagedService(service, "start")
            if (ok) null else "$service: ${message.ifBlank { "failed to start" }}"
        }
        if (failures.isEmpty()) true to
            if (configured.isEmpty()) "No Debian services are enabled for app startup."
            else "Enabled Debian services started."
        else false to failures.joinToString("; ")
    }

    suspend fun stopRunningAppServices(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val running = listOf("apache2", "mariadb", "ssh", "cron")
            .filter { isAppManagedServiceRunning(it) }
        val failures = running.mapNotNull { service ->
            val (ok, message) = runAppManagedService(service, "stop")
            if (ok) null else "$service: ${message.ifBlank { "failed to stop" }}"
        }
        if (failures.isEmpty()) true to
            if (running.isEmpty()) "No app-managed Debian services are running."
            else "Running Debian services stopped."
        else false to failures.joinToString("; ")
    }

    suspend fun runXamppAction(action: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val (prepared, prepareMessage) = ensureMountedAndConfigured()
        if (!prepared) return@withContext false to prepareMessage
        val safeAction = when (action) {
            "start", "stop", "restart", "status" -> action
            else -> return@withContext false to "Unsupported XAMPP action."
        }
        if (safeAction == "status") {
            val running = XAMPP_SERVICES.filter { isAppManagedServiceRunning(it) }
            return@withContext true to if (running.isEmpty()) "XAMPP services are stopped."
            else "Running: ${running.joinToString(", ")}. Android URL: http://127.0.0.1:8080"
        }
        val order = if (safeAction == "stop") listOf("apache2", "mariadb")
        else listOf("mariadb", "apache2")
        val results = order.map { runAppManagedService(it, safeAction) }
        val failures = results.mapIndexedNotNull { index, (ok, message) ->
            if (ok) null else "${order[index]}: ${message.ifBlank { "failed" }}"
        }
        if (failures.isEmpty()) true to when (safeAction) {
            "start", "restart" -> "XAMPP is running. Android URL: http://127.0.0.1:8080"
            else -> "XAMPP services stopped."
        } else false to failures.joinToString("; ")
    }

    suspend fun setupXampp(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!isInstalled()) return@withContext false to "Debian is not installed."
        val script = """
            POLICY_PATH='$ROOTFS_DIR/usr/sbin/policy-rc.d'
            CREATED_POLICY=0
            if [ ! -e "${'$'}POLICY_PATH" ]; then
                printf '#!/bin/sh\nexit 101\n' > "${'$'}POLICY_PATH"
                chmod 755 "${'$'}POLICY_PATH"
                CREATED_POLICY=1
            fi
            cleanup_policy() {
                if [ "${'$'}CREATED_POLICY" -eq 1 ]; then rm -f "${'$'}POLICY_PATH"; fi
            }
            trap cleanup_policy EXIT
            trap 'exit 1' HUP INT TERM
            ${buildIsolatedChrootCommand(
                "exec /usr/bin/setpriv --bounding-set=-sys_boot,-sys_admin " +
                    "/usr/bin/env -i HOME=/root DEBIAN_FRONTEND=noninteractive " +
                    "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin " +
                    "/bin/sh /usr/local/bin/setup-lampp"
            )} 2>&1 || exit ${'$'}?
        """.trimIndent()
        val (ok, output) = runRootWithStatus(script)
        if (!ok) return@withContext false to output.ifBlank { "XAMPP setup failed." }
        val (networkConfigured, networkMessage) = configureXamppLoopback()
        if (!networkConfigured) return@withContext false to networkMessage
        true to "XAMPP setup complete; start Apache/MariaDB individually from the service controls."
    }

    private suspend fun runAppManagedService(service: String, action: String): Pair<Boolean, String> {
        if (service !in APP_MANAGED_SERVICES) return false to "Unsupported service."
        if (action == "start") {
            val configResult = when (service) {
                "apache2" -> configureApacheLoopback()
                "mariadb" -> configureMariaDbLoopback()
                "ssh" -> configureSshLoopback()
                else -> true to ""
            }
            if (!configResult.first) return false to configResult.second
        }
        val (ok, output) = runRootWithStatus(
            "chroot '$ROOTFS_DIR' /usr/local/sbin/rootterm-service '$action' '$service' 2>&1"
        )
        return ok to output.ifBlank { "$service: $action ${if (ok) "completed" else "failed"}." }
    }

    private suspend fun configureXamppLoopback(): Pair<Boolean, String> {
        val (apacheConfigured, apacheMessage) = configureApacheLoopback()
        if (!apacheConfigured) return false to apacheMessage
        return configureMariaDbLoopback()
    }

    private suspend fun configureApacheLoopback(): Pair<Boolean, String> {
        val script = """
            APACHE_CONF='$ROOTFS_DIR/etc/apache2'
            if [ ! -f "${'$'}APACHE_CONF/ports.conf" ]; then
                echo "Apache is not installed."
                exit 1
            fi
            find "${'$'}APACHE_CONF" -type f -name '*.conf' -exec sed -i -E \
                -e 's|^[[:space:]]*Listen[[:space:]]+(\*:|0\.0\.0\.0:)?80[[:space:]]*$|Listen 127.0.0.1:8080|' \
                -e 's|^[[:space:]]*Listen[[:space:]]+(\*:|0\.0\.0\.0:)?443[[:space:]]*$|Listen 127.0.0.1:8443|' \
                -e 's|^[[:space:]]*Listen[[:space:]]+127\.0\.0\.1:80[[:space:]]*$|Listen 127.0.0.1:8080|' \
                -e 's|^[[:space:]]*Listen[[:space:]]+127\.0\.0\.1:443[[:space:]]*$|Listen 127.0.0.1:8443|' \
                -e 's|<VirtualHost[[:space:]]+\*:80>|<VirtualHost 127.0.0.1:8080>|g' \
                -e 's|<VirtualHost[[:space:]]+\*:443>|<VirtualHost 127.0.0.1:8443>|g' {} +
            UNBOUND=${'$'}(grep -R -h -E '^[[:space:]]*Listen[[:space:]]+' "${'$'}APACHE_CONF" --include='*.conf' 2>/dev/null |
                grep -v -E '^[[:space:]]*Listen[[:space:]]+127\.0\.0\.1:[0-9]+[[:space:]]*${'$'}' || true)
            if [ -n "${'$'}UNBOUND" ]; then
                echo "Apache has a non-loopback or custom listener; refusing to expose it. Review /etc/apache2 configuration."
                exit 1
            fi
        """.trimIndent()
        val (ok, output) = runRootWithStatus(script)
        return ok to output.ifBlank {
            if (ok) "Apache is restricted to Android loopback."
            else "Could not safely configure Apache for local-only access."
        }
    }

    private suspend fun configureMariaDbLoopback(): Pair<Boolean, String> {
        val script = """
            MYSQL_CONF='$ROOTFS_DIR/etc/mysql/mariadb.conf.d/50-server.cnf'
            if [ ! -f "${'$'}MYSQL_CONF" ]; then
                echo "MariaDB bind configuration was not found."
                exit 1
            fi
            if grep -q -E '^[#[:space:]]*bind-address' "${'$'}MYSQL_CONF"; then
                sed -i -E 's|^[#[:space:]]*bind-address.*|bind-address = 127.0.0.1|' "${'$'}MYSQL_CONF"
            else
                echo 'bind-address = 127.0.0.1' >> "${'$'}MYSQL_CONF"
            fi
        """.trimIndent()
        val (ok, output) = runRootWithStatus(script)
        return ok to output.ifBlank {
            if (ok) "MariaDB is restricted to Android loopback."
            else "Could not safely configure MariaDB for local-only access."
        }
    }

    private suspend fun configureSshLoopback(): Pair<Boolean, String> {
        val script = """
            SSH_CONF='$ROOTFS_DIR/etc/ssh/sshd_config'
            if [ ! -f "${'$'}SSH_CONF" ]; then
                echo "OpenSSH server is not installed."
                exit 1
            }
            sed -i -E \
                -e '/^[[:space:]]*ListenAddress[[:space:]]/d' \
                -e '/^[[:space:]]*Port[[:space:]]/d' \
                "${'$'}SSH_CONF"
            printf '\nPort 2222\nListenAddress 127.0.0.1\n' >> "${'$'}SSH_CONF"
            chroot '$ROOTFS_DIR' /usr/sbin/sshd -t -f /etc/ssh/sshd_config || exit 1
        """.trimIndent()
        val (ok, output) = runRootWithStatus(script)
        return ok to output.ifBlank {
            if (ok) "SSH is restricted to Android loopback on port 2222."
            else "Could not safely configure SSH for local-only access."
        }
    }

    private suspend fun isAppManagedServiceRunning(service: String): Boolean {
        if (service !in APP_MANAGED_SERVICES) return false
        return runRootQuiet(
            "chroot '$ROOTFS_DIR' /usr/local/sbin/rootterm-service is-active '$service' >/dev/null 2>&1"
        )
    }

    private fun buildIsolatedChrootCommand(command: String): String = """
        chroot '$ROOTFS_DIR' /usr/bin/unshare --mount --fork /bin/sh -c '
            set -e
            PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
            export PATH
            for path in /dev /proc /sys /tmp; do
                [ ! -L "${'$'}path" ] || { echo "Unsafe symlink at ${'$'}path"; exit 1; }
                [ -d "${'$'}path" ] || { echo "Missing mountpoint ${'$'}path"; exit 1; }
            done
            mount --make-rprivate / || exit 1
            mount -t proc -o nosuid,nodev,noexec proc /proc || exit 1
            mount -t tmpfs -o mode=755,nosuid tmpfs /dev || exit 1
            mkdir -p /dev/pts /dev/shm || exit 1
            mknod -m 666 /dev/null c 1 3 || exit 1
            mknod -m 666 /dev/zero c 1 5 || exit 1
            mknod -m 666 /dev/random c 1 8 || exit 1
            mknod -m 666 /dev/urandom c 1 9 || exit 1
            mount -t devpts -o newinstance,mode=0620,ptmxmode=0666 devpts /dev/pts || exit 1
            ln -sf pts/ptmx /dev/ptmx
            ln -sf /proc/self/fd /dev/fd
            ln -sf /proc/self/fd/0 /dev/stdin
            ln -sf /proc/self/fd/1 /dev/stdout
            ln -sf /proc/self/fd/2 /dev/stderr
            mount -t tmpfs -o mode=1777,nosuid,nodev,size=32M tmpfs /dev/shm || exit 1
            mount -t sysfs -o ro,nosuid,nodev,noexec sysfs /sys || exit 1
            mount --bind /proc/sys /proc/sys || exit 1
            mount -o remount,bind,ro /proc/sys || exit 1
            mount -t tmpfs -o mode=1777,nosuid,nodev,size=128M tmpfs /tmp || exit 1
            $command
        '
    """.trimIndent()

    private suspend fun runSystemdCommand(arguments: List<String>): Pair<Boolean, String> {
        if (!isSystemdRunning()) {
            return false to "Debian systemd is not running. Press DEB to start it."
        }
        val pid = runRootOutput("cat '${ShellManager.SYSTEMD_PID_FILE}' 2>/dev/null").trim()
        if (!pid.matches(Regex("[0-9]+")) ||
            !runRootQuiet("[ -S /proc/$pid/root/run/systemd/private ]")
        ) {
            return false to "Debian systemd is not running. Press DEB to start it."
        }
        val quotedArgs = arguments.joinToString(" ") { "'${it.replace("'", "'\\''")}'" }
        val script = """
            chroot '$ROOTFS_DIR' /usr/bin/setpriv --bounding-set=-sys_boot \
                /usr/bin/nsenter --target '$pid' --mount --pid --uts --ipc \
                /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin \
                /usr/bin/systemctl --no-pager $quotedArgs 2>&1
        """.trimIndent()
        return runRootWithStatus(script)
    }

    private fun downloadFile(urlStr: String, dest: File, onProgress: (Int) -> Unit): Boolean {
        return try {
            var currentUrl = urlStr
            var conn: HttpURLConnection
            var redirects = 0
            while (true) {
                conn = URL(currentUrl).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                val code = conn.responseCode
                if (code in 300..399 && redirects < 5) {
                    currentUrl = conn.getHeaderField("Location") ?: break
                    conn.disconnect()
                    redirects++
                } else {
                    break
                }
            }
            if (conn.responseCode !in 200..299) return false

            val total = conn.contentLengthLong
            var downloaded = 0L
            var lastReported = -10

            conn.inputStream.use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val pct = ((downloaded * 100) / total).toInt()
                            if (pct >= lastReported + 10) {
                                lastReported = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun runRootQuiet(script: String): Boolean {
        return try {
            val su = ShellManager.findSuPath() ?: "su"
            val p = ProcessBuilder(su, "-mm", "-c", script).start()
            p.waitFor() == 0
        } catch (_: Exception) {
            false
        }
    }

    private fun runRootWithStatus(script: String): Pair<Boolean, String> {
        return try {
            val su = ShellManager.findSuPath() ?: "su"
            val p = ProcessBuilder(su, "-mm", "-c", script).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            val err = p.errorStream.bufferedReader().readText().trim()
            val ok = p.waitFor() == 0
            val msg = listOf(out, err).filter { it.isNotEmpty() }.joinToString("\n")
            ok to msg
        } catch (e: Exception) {
            false to (e.message ?: "Root command error")
        }
    }

    private fun runRootOutput(script: String): String {
        return try {
            val su = ShellManager.findSuPath() ?: "su"
            val p = ProcessBuilder(su, "-mm", "-c", script).start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            out
        } catch (_: Exception) {
            ""
        }
    }
}
