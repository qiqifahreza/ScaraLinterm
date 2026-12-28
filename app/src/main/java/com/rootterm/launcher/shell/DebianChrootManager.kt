package com.rootterm.launcher.shell

import android.content.Context
import kotlinx.coroutines.sync.withLock
import android.os.Build
import com.rootterm.launcher.data.ActiveLinuxWindow
import com.rootterm.launcher.data.LinuxWindowRegistry
import com.rootterm.launcher.data.ServiceAutostartDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

class DebianChrootManager(private val context: Context) {

    companion object {
        private val displayLock = kotlinx.coroutines.sync.Mutex()
        internal const val SHA256 = "fb6a741b8ebdb8895454616bc74aabf9b39d0f440b9255dc7519198f6865118b"
        const val ROOTFS_DIR = "/data/local/debian-trixie"
        internal const val ARCHIVE = "debian-arm64.tgz"
        const val ENTER = "/system/bin/sh $ROOTFS_DIR/usr/local/lib/rootterm/debian-manager.sh"
        private val mountLock = kotlinx.coroutines.sync.Mutex()
    }

    fun isArm64Device(): Boolean {
        return Build.SUPPORTED_ABIS.any { it.contains("arm64") || it.contains("aarch64") }
    }

    suspend fun isInstalled(): Boolean = withContext(Dispatchers.IO) {
        runRootQuiet("test -x $ROOTFS_DIR/bin/bash || test -x $ROOTFS_DIR/usr/bin/bash")
    }

    suspend fun isIdentityConfigured(): Boolean = withContext(Dispatchers.IO) {
        runRootQuiet("test -f $ROOTFS_DIR/etc/rootterm_configured_v3")
    }

    suspend fun isGuiInstalled(): Boolean = withContext(Dispatchers.IO) {
        runRootQuiet("test -x $ROOTFS_DIR/usr/bin/openbox && test -x $ROOTFS_DIR/usr/bin/Xtigervnc")
    }

    suspend fun isLamppInstalled(): Boolean = withContext(Dispatchers.IO) {
        runRootQuiet("test -x $ROOTFS_DIR/usr/sbin/apache2 && test -x $ROOTFS_DIR/usr/sbin/mariadbd")
    }

    private var configuredToken: String? = null

    suspend fun ensureMountedAndConfigured(bridgeToken: String = "", force: Boolean = false): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        mountLock.withLock {
            val token = bridgeToken.ifEmpty { configuredToken.orEmpty() }
            if (!force && token == configuredToken && runRootQuiet("$ENTER /usr/bin/test -S /run/systemd/private")) {
                return@withLock true to "Debian systemd ready"
            }
            configuredToken = null
            configure(token).also { if (it.first) configuredToken = token }
        }
    }

    private suspend fun configure(bridgeToken: String, mountsOnly: Boolean = false): Pair<Boolean, String> {
        if (!isInstalled()) {
            return false to "Debian Trixie rootfs not found at $ROOTFS_DIR"
        }

        val port = AndroidBridgeServer.PORT
        val d = '$'
        val tokenClause = if (bridgeToken.isNotBlank()) {
            "printf '%s\\n' '$bridgeToken' > $ROOTFS_DIR/etc/rootterm_bridge_token && chmod 644 $ROOTFS_DIR/etc/rootterm_bridge_token"
        } else {
            "true"
        }

        val storageSource = android.os.Environment.getExternalStorageDirectory().absolutePath
        val storageMount = File(ROOTFS_DIR, "sdcard").absolutePath
        fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }
        val mountScript = """
            is_mounted() { awk -v p="$1" '$5==p {ok=1} END {exit !ok}' /proc/self/mountinfo; }
            set -e
            mkdir -p $ROOTFS_DIR/dev $ROOTFS_DIR/proc $ROOTFS_DIR/sys $storageMount $ROOTFS_DIR/tmp $ROOTFS_DIR/usr/local/bin $ROOTFS_DIR/etc/profile.d
            chmod 1777 $ROOTFS_DIR/tmp 2>/dev/null || true

            if ! is_mounted $ROOTFS_DIR; then
                mount -o bind $ROOTFS_DIR $ROOTFS_DIR
                # Do not propagate guest submounts back through the self-bind.
                chroot $ROOTFS_DIR /usr/bin/mount --make-private / || exit 1
            fi
            mount -o remount,rw,dev,suid $ROOTFS_DIR 2>/dev/null || true

            is_mounted $ROOTFS_DIR/proc || mount -t proc proc $ROOTFS_DIR/proc
            is_mounted $ROOTFS_DIR/sys || mount -t sysfs sysfs $ROOTFS_DIR/sys

            if ! is_mounted $ROOTFS_DIR/dev; then
                mount -o bind,rw /dev $ROOTFS_DIR/dev
            fi
            mount -o remount,rw,dev $ROOTFS_DIR/dev 2>/dev/null || true

            # Android's /dev may have no shm directory after boot. debian-init.sh
            # creates both devpts and shm only inside its private /dev.
            if [ ! -f "$ROOTFS_DIR/etc/rootterm_private_storage" ]; then
                is_mounted $storageMount || mount -o bind "$storageSource" $storageMount
                is_mounted $storageMount || exit 1
            fi

            for dir in "$ROOTFS_DIR" "$ROOTFS_DIR/proc" "$ROOTFS_DIR/sys" "$ROOTFS_DIR/dev"; do
                is_mounted "${d}dir" || { echo "Missing mount: ${d}dir"; exit 1; }
            done
            set +e
            chmod 4755 $ROOTFS_DIR/usr/bin/sudo $ROOTFS_DIR/bin/su $ROOTFS_DIR/usr/bin/su 2>/dev/null || true
            [ -s $ROOTFS_DIR/var/lib/apt/extended_states ] || echo "" > $ROOTFS_DIR/var/lib/apt/extended_states 2>/dev/null || true
            rm -f $ROOTFS_DIR/lib/lsb/init-functions.d/99-plymouth $ROOTFS_DIR/etc/init.d/plymouth* 2>/dev/null || true

            if [ ! -f $ROOTFS_DIR/etc/resolv.conf ] || ! grep -q "8.8.8.8" $ROOTFS_DIR/etc/resolv.conf; then
                printf "nameserver 8.8.8.8\nnameserver 1.1.1.1\n" > $ROOTFS_DIR/etc/resolv.conf
            fi
            if [ ! -f $ROOTFS_DIR/etc/hosts ]; then
                printf "127.0.0.1 localhost\n::1 localhost\n" > $ROOTFS_DIR/etc/hosts
            fi

            mkdir -p $ROOTFS_DIR/etc/apt/apt.conf.d
            echo 'APT::Sandbox::User "root";' > $ROOTFS_DIR/etc/apt/apt.conf.d/01android

            $tokenClause
            # Retire only the exact shim shipped by RootTerm 1.2.0.
            legacy=$ROOTFS_DIR/usr/local/bin/systemctl
            if [ -e "${d}legacy" ]; then
                if sha256sum "${d}legacy" | grep -q '^945fb5170f2f33493b02ebb61cce19cafb014dbc999aaf8b66905d11e516528e '; then
                    mv -n "${d}legacy" "${d}legacy.rootterm-legacy" || exit 1
                fi
                [ ! -e "${d}legacy" ] || { echo "Custom /usr/local/bin/systemctl shadows Debian systemctl"; exit 1; }
            fi
            lib=$ROOTFS_DIR/usr/local/lib/rootterm
            mkdir -p "${d}lib" || exit 1
            cat > "${d}lib/init.new" <<'RT_INIT'
${asset("debian-init.sh")}
RT_INIT
            cat > "${d}lib/manager.new" <<'RT_MANAGER'
${asset("debian-manager.sh")}
RT_MANAGER
            mv "${d}lib/init.new" "${d}lib/debian-init.sh" || exit 1
            mv "${d}lib/manager.new" "${d}lib/debian-manager.sh" || exit 1

            cat << 'ROUTE_EOF' > $ROOTFS_DIR/usr/local/lib/rootterm/route-app
${asset("route-app.sh")}
ROUTE_EOF
            chmod 755 $ROOTFS_DIR/usr/local/lib/rootterm/route-app
            chroot "$ROOTFS_DIR" /bin/sh <<'INDEX_GUI'
${asset("index-gui.sh")}
INDEX_GUI
            cat << 'HOOKS_EOF' > $ROOTFS_DIR/etc/profile.d/rootterm_hooks.sh
if [ "${d}ROOTTERM_HOME" = 1 ]; then
    case ":${d}PATH:" in
        *:/usr/local/lib/rootterm/home:*) ;;
        *) export PATH="/usr/local/lib/rootterm/home:${d}PATH" ;;
    esac
fi
export DISABLE_AUTO_TITLE="true"
if [ -n "${d}ZSH_VERSION" ]; then
    _rt_preexec() {
        local cmd=""
        for w in ${d}(printf '%s' "${d}1"); do
            case "${d}w" in
                sudo|env|command|time|nohup|*=*) continue ;;
                *) cmd="${d}{w##*/}"; break ;;
            esac
        done
        [ -n "${d}cmd" ] && printf '\033]0;__RT_CMD__:%s\007' "${d}cmd"
    }
    _rt_precmd() {
        printf '\033]0;__RT_IDLE__\007'
    }
    autoload -Uz add-zsh-hook 2>/dev/null && {
        add-zsh-hook preexec _rt_preexec
        add-zsh-hook precmd _rt_precmd
    }
elif [ -n "${d}BASH_VERSION" ]; then
    _rt_at_prompt=1
    _rt_precmd() {
        _rt_at_prompt=1
        printf '\033]0;__RT_IDLE__\007'
    }
    _rt_preexec() {
        [ -z "${d}_rt_at_prompt" ] && return
        _rt_at_prompt=""
        local raw="${d}BASH_COMMAND"
        [ "${d}raw" = "_rt_precmd" ] && return
        local cmd=""
        for w in ${d}raw; do
            case "${d}w" in
                sudo|env|command|time|nohup|*=*) continue ;;
                *) cmd="${d}{w##*/}"; break ;;
            esac
        done
        [ -n "${d}cmd" ] && printf '\033]0;__RT_CMD__:%s\007' "${d}cmd"
    }
    case "${d}PROMPT_COMMAND" in
        *_rt_precmd*) ;;
        *) PROMPT_COMMAND="_rt_precmd${d}{PROMPT_COMMAND:+;${d}PROMPT_COMMAND}" ;;
    esac
    trap '_rt_preexec' DEBUG
fi
HOOKS_EOF
            chmod 644 $ROOTFS_DIR/etc/profile.d/rootterm_hooks.sh
            for rc in $ROOTFS_DIR/etc/zsh/zshrc $ROOTFS_DIR/etc/bash.bashrc $ROOTFS_DIR/root/.zshrc $ROOTFS_DIR/root/.bashrc $ROOTFS_DIR/home/*/.zshrc $ROOTFS_DIR/home/*/.bashrc; do
                if [ -f "${d}rc" ] && ! grep -q "rootterm_hooks.sh" "${d}rc" 2>/dev/null; then
                    printf '\n[ -f /etc/profile.d/rootterm_hooks.sh ] && . /etc/profile.d/rootterm_hooks.sh\n' >> "${d}rc"
                fi
            done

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
export ROOTTERM_HOME=1
export SHELL="${d}USER_SHELL"
export HOME="${d}USER_HOME"
export USER="${d}TARGET_USER"
cd "${d}USER_HOME" 2>/dev/null || cd /
if [ "${d}TARGET_USER" = "root" ]; then
    if [ "${d}#" -gt 0 ]; then exec "${d}USER_SHELL" -lc "${d}1"; fi
    exec "${d}USER_SHELL" -il
else
    if [ "${d}#" -gt 0 ]; then exec su -l "${d}TARGET_USER" -s "${d}USER_SHELL" -w ROOTTERM_HOME,TERM,COLORTERM -c "${d}1"; fi
    exec su -l "${d}TARGET_USER" -s "${d}USER_SHELL" -w ROOTTERM_HOME,TERM,COLORTERM,DISPLAY,MOZ_FAKE_NO_SANDBOX
fi
ENTER_EOF
            chmod 755 $ROOTFS_DIR/usr/local/bin/enter-shell

            # Power Management CLI (lockscreen, suspend, refresh, reboot, poweroff, shutdown, halt, hibernate)
            cat << 'LOCK_EOF' > $ROOTFS_DIR/usr/local/bin/lockscreen
#!/bin/sh
exec /usr/local/bin/android "__POWER_LOCK__"
LOCK_EOF

            cat << 'SUSPEND_EOF' > $ROOTFS_DIR/usr/local/bin/suspend
#!/bin/sh
exec /usr/local/bin/android "__POWER_SLEEP__"
SUSPEND_EOF

            cat << 'REFRESH_EOF' > $ROOTFS_DIR/usr/local/bin/refresh
#!/bin/sh
exec /usr/local/bin/android "__REFRESH_ENV__"
REFRESH_EOF

            cat << 'HIB_EOF' > $ROOTFS_DIR/usr/local/bin/hibernate
#!/bin/sh
if grep -qw "disk" /sys/power/state 2>/dev/null; then
    echo "disk" > /sys/power/state
elif [ "${d}1" = "--suspend" ]; then
    for s in apache2 mariadb ssh cron; do
        /usr/bin/systemctl stop "${d}s" >/dev/null 2>&1 || true
    done
    exec /usr/local/bin/android "__POWER_SLEEP__"
else
    echo "[UNSUPPORTED] Linux S4 hibernate-to-disk is not supported by this Android kernel (/sys/power/state: ${d}(cat /sys/power/state 2>/dev/null))." >&2
    echo "Tip: Use 'suspend' or 'hibernate --suspend' to stop Debian services and sleep screen." >&2
    exit 1
fi
HIB_EOF

            cat << 'REBOOT_EOF' > $ROOTFS_DIR/usr/local/bin/reboot
#!/bin/sh
FORCE=0
TARGET=""
for arg in "${d}@"; do
    case "${d}arg" in
        -f|--force) FORCE=1 ;;
        recovery|bootloader|fastboot) TARGET="${d}arg" ;;
    esac
done
if [ "${d}FORCE" -eq 0 ]; then
    printf "Reboot Android host device${d}{TARGET:+ into ${d}TARGET}? [y/N]: "
    read -r ans
    case "${d}ans" in
        y|Y|yes|YES) ;;
        *) echo "Reboot canceled."; exit 0 ;;
    esac
fi
if [ -n "${d}TARGET" ]; then
    exec /usr/local/bin/android "__POWER_REBOOT__ ${d}TARGET"
else
    exec /usr/local/bin/android "__POWER_REBOOT__"
fi
REBOOT_EOF

            cat << 'PWROFF_EOF' > $ROOTFS_DIR/usr/local/bin/poweroff
#!/bin/sh
FORCE=0
CHROOT_ONLY=0
for arg in "${d}@"; do
    case "${d}arg" in
        -f|--force) FORCE=1 ;;
        --chroot) CHROOT_ONLY=1 ;;
    esac
done
if [ "${d}CHROOT_ONLY" -eq 1 ]; then
    for s in apache2 mariadb ssh cron; do
        /usr/bin/systemctl stop "${d}s" >/dev/null 2>&1 || true
    done
    pkill -x openbox >/dev/null 2>&1 || true
    pkill -x Xtigervnc >/dev/null 2>&1 || true
    echo "[OK] Debian services and X11 displays stopped."
    exit 0
fi
if [ "${d}FORCE" -eq 0 ]; then
    printf "Power off Android host device (Debian services will stop safely first)? [y/N]: "
    read -r ans
    case "${d}ans" in
        y|Y|yes|YES) ;;
        *) echo "Poweroff canceled. Tip: use 'poweroff --chroot' to stop only Debian services."; exit 0 ;;
    esac
fi
exec /usr/local/bin/android "__POWER_SHUTDOWN__"
PWROFF_EOF

            cat << 'SHUTDOWN_EOF' > $ROOTFS_DIR/usr/local/bin/shutdown
#!/bin/sh
for arg in "${d}@"; do
    case "${d}arg" in
        -r|--reboot) exec /usr/local/bin/reboot -f ;;
        -c) echo "No scheduled shutdown to cancel."; exit 0 ;;
        --chroot) exec /usr/local/bin/poweroff --chroot ;;
        now|-h|-P|--poweroff) exec /usr/local/bin/poweroff ;;
    esac
done
exec /usr/local/bin/poweroff
SHUTDOWN_EOF

            cp $ROOTFS_DIR/usr/local/bin/poweroff $ROOTFS_DIR/usr/local/bin/halt
            chmod 755 $ROOTFS_DIR/usr/local/bin/lockscreen $ROOTFS_DIR/usr/local/bin/suspend $ROOTFS_DIR/usr/local/bin/refresh                       $ROOTFS_DIR/usr/local/bin/hibernate $ROOTFS_DIR/usr/local/bin/reboot $ROOTFS_DIR/usr/local/bin/poweroff                       $ROOTFS_DIR/usr/local/bin/shutdown $ROOTFS_DIR/usr/local/bin/halt


            cat << 'BRIDGE_EOF' > $ROOTFS_DIR/usr/local/bin/android
#!/bin/bash
read -r TOKEN < /etc/rootterm_bridge_token || exit 1
exec 3<>/dev/tcp/127.0.0.1/$port || exit 1
printf '%s|%s\n' "${d}TOKEN" "${d}*" >&3
cat <&3
BRIDGE_EOF
            chmod 755 $ROOTFS_DIR/usr/local/bin/android

            for bcmd in am pm; do
                cat <<'ANDROID_APP' > "$ROOTFS_DIR/usr/local/bin/${d}bcmd"
#!/bin/sh
if [ "${d}1" = launch ]; then
    [ "${d}#" = 2 ] && [ -n "${d}2" ] || { echo "Usage: ${d}{0##*/} launch package.name" >&2; exit 2; }
    exec /usr/local/bin/open "${d}2"
fi
exec /usr/local/bin/android "${d}{0##*/} ${d}*"
ANDROID_APP
                chmod 755 "$ROOTFS_DIR/usr/local/bin/${d}bcmd"
            done
            for bcmd in cmd dumpsys settings getprop wm input logcat; do
                printf '#!/bin/sh\nexec /usr/local/bin/android "%s %s"\n' "${d}bcmd" '${d}*' > "$ROOTFS_DIR/usr/local/bin/${d}bcmd"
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
  *) echo "Application not found: ${d}*" >&2; exit 1 ;;
esac
OPEN_EOF

            cat << 'LAMPP_EOF' > $ROOTFS_DIR/usr/local/bin/lampp
#!/bin/sh
mkdir -p /run/mysqld
chown -R mysql:mysql /run/mysqld /var/log/mysql /var/lib/mysql 2>/dev/null || true
case "${d}1" in
  start)
    /usr/bin/systemctl start mariadb apache2 || exit 1
    echo "Apache2 : http://127.0.0.1:8080"
    echo "phpMyAdm: http://127.0.0.1:8080/phpmyadmin"
    echo "MariaDB : 127.0.0.1:3306"
    ;;
  stop)
    /usr/bin/systemctl stop apache2 mariadb
    ;;
  restart) "${d}0" stop; "${d}0" start ;;
  status)
    /usr/bin/systemctl --no-pager status mariadb apache2
    ;;
  *) echo "Usage: sudo lampp {start|stop|restart|status}"; exit 1 ;;
esac
LAMPP_EOF
            chmod 755 $ROOTFS_DIR/usr/local/bin/apps $ROOTFS_DIR/usr/local/bin/desktop $ROOTFS_DIR/usr/local/bin/setup-gui $ROOTFS_DIR/usr/local/bin/open $ROOTFS_DIR/usr/local/bin/lampp
        """.trimIndent()

        val (ok, details) = try {
            runBounded(ProcessBuilder(ShellManager.findSuPath() ?: "su", "-mm", "-c", mountScript))
        } catch (e: Exception) {
            return false to (e.message ?: "Mount failed")
        }
        if (!ok) return false to "Failed to mount Debian Trixie chroot: $details"
        if (mountsOnly) return true to "Mounted"
        return try {
            runBounded(ProcessBuilder(ShellManager.findSuPath() ?: "su", "-mm", "-c", "$ENTER start"))
                .let { (started, log) ->
                    started to if (started) "Debian systemd ready" else "Debian systemd unavailable: $log"
                }
        } catch (e: Exception) {
            false to (e.message ?: "Unable to start Debian systemd")
        }
    }

    suspend fun setupSystemd(token: String, onProgress: (String) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            mountLock.withLock {
                val (mounted, details) = configure(token, mountsOnly = true)
                if (!mounted) {
                    onProgress("[ERROR] $details")
                    return@withLock false
                }
                if (!runRootQuiet("test -x $ROOTFS_DIR/usr/lib/systemd/systemd && test -x $ROOTFS_DIR/usr/bin/systemctl && test -x $ROOTFS_DIR/usr/bin/dbus-daemon")) {
                    onProgress("Installing Debian systemd, dbus and util-linux...")
                    val install = "apt-get update && apt-get install -y --no-install-recommends systemd dbus util-linux"
                    if (runChrootStreaming(install, onProgress, bootstrap = true) != 0) return@withLock false
                }
                val (ready, message) = configure(token)
                onProgress(message)
                ready
            }
        }

    suspend fun controlService(serviceName: String, action: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (serviceName !in ServiceAutostartDatabase.ALLOWED_SERVICES) {
            return@withContext false to "Service '$serviceName' is not in allowlist."
        }
        if (action !in setOf("start", "stop", "restart", "status")) {
            return@withContext false to "Unsupported service action '$action'."
        }
        val (ok, out) = systemctl("$action $serviceName.service")
        ok to out.ifBlank { "$serviceName $action: ${if (ok) "ok" else "failed"}" }
    }

    private fun systemctl(arguments: String): Pair<Boolean, String> = try {
        val script = "$ENTER /usr/bin/env -i PATH=/usr/sbin:/usr/bin:/sbin:/bin /usr/bin/systemctl --no-pager --no-ask-password $arguments"
        runBounded(ProcessBuilder(ShellManager.findSuPath() ?: "su", "-mm", "-c", script), 100_000)
    } catch (e: Exception) {
        false to (e.message ?: "systemctl unavailable")
    }

    suspend fun snapSupport(): List<String> = withContext(Dispatchers.IO) {
        val probe = """
            if [ -x $ROOTFS_DIR/usr/bin/snap ]; then
                if $ENTER /usr/bin/test -c /dev/fuse && [ -x $ROOTFS_DIR/usr/bin/squashfuse ]; then
                    echo "SquashFUSE"
                elif grep -qw squashfs /proc/filesystems; then
                    echo "Kernel SquashFS"
                else
                    echo "Mount unavailable"
                fi
            else
                echo "Not installed"
            fi
            if [ -r /sys/module/apparmor/parameters/enabled ]; then
                grep -q '^Y' /sys/module/apparmor/parameters/enabled && echo "Kernel enabled" || echo "Disabled"
            elif zcat /proc/config.gz 2>/dev/null | grep -q '^# CONFIG_SECURITY_APPARMOR is not set'; then
                echo "Unsupported kernel"
            else
                echo "Not detected"
            fi
        """.trimIndent()
        runRootOutput(probe).lines().filter { it.isNotBlank() }
    }

    suspend fun getServiceStatuses(): Map<String, Boolean> = withContext(Dispatchers.IO) {
        val units = ServiceAutostartDatabase.ALLOWED_SERVICES.joinToString(" ") { "$it.service" }
        val (ok, out) = systemctl("show --property=Id,ActiveState $units")
        if (ok) serviceStates(out) else emptyMap()
    }

    suspend fun startAutostartServices(services: List<String>): String? = withContext(Dispatchers.IO) {
        val allowed = services.intersect(ServiceAutostartDatabase.ALLOWED_SERVICES.toSet())
        if (allowed.isEmpty()) return@withContext null
        val (ok, message) = systemctl("start " + allowed.joinToString(" ") { "$it.service" })
        if (!ok) return@withContext message.ifBlank { "Failed to start ${allowed.joinToString()}" }
        autostartFailure(allowed, getServiceStatuses())
    }

    suspend fun removeConfirmedInstallation(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        mountLock.withLock {
            displayLock.withLock {
                configuredToken = null
                val script = context.assets.open("remove-debian.sh").bufferedReader().use { it.readText() }
                runBounded(ProcessBuilder(ShellManager.findSuPath() ?: "su", "-mm", "-c", script), 900_000)
            }
        }
    }

    suspend fun stopAllManagedServices() = withContext(Dispatchers.IO) {
        val running = getServiceStatuses().filter { it.value && it.key in ServiceAutostartDatabase.ALLOWED_SERVICES }
        if (running.isNotEmpty()) systemctl("stop " + running.keys.joinToString(" ") { "$it.service" })
    }

    suspend fun setupLamppStreaming(onProgress: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val (mounted, mMsg) = ensureMountedAndConfigured()
        if (!mounted) {
            onProgress("[ERROR] $mMsg")
            return@withContext false
        }
        val script = """
            (apt-get update || true)
            echo "phpmyadmin phpmyadmin/reconfigure-webserver multiselect apache2" | debconf-set-selections
            echo "phpmyadmin phpmyadmin/dbconfig-install boolean false" | debconf-set-selections
            DEBIAN_FRONTEND=noninteractive apt-get install -y apache2 mariadb-server php libapache2-mod-php php-mysql php-mbstring php-zip php-gd php-curl php-xml phpmyadmin
            mkdir -p /opt/lampp/htdocs /run/mysqld /etc/mysql/mariadb.conf.d
            chown -R mysql:mysql /run/mysqld /var/log/mysql /var/lib/mysql 2>/dev/null || true
            printf "Listen 127.0.0.1:8080\n<IfModule ssl_module>\n    Listen 127.0.0.1:8443\n</IfModule>\n" > /etc/apache2/ports.conf
            sed -i 's|<VirtualHost \*:80>|<VirtualHost 127.0.0.1:8080>|g; s|/var/www/html|/opt/lampp/htdocs|g' /etc/apache2/sites-available/000-default.conf
            sed -i 's|/var/www/|/opt/lampp/|g' /etc/apache2/apache2.conf
            echo "ServerName 127.0.0.1" > /etc/apache2/conf-available/servername.conf
            a2enconf servername >/dev/null 2>&1 || true
            printf "[mysqld]\nbind-address = 127.0.0.1\nport = 3306\n" > /etc/mysql/mariadb.conf.d/99-scara-loopback.cnf
            [ -f /opt/lampp/htdocs/index.php ] || echo "<?php phpinfo(); ?>" > /opt/lampp/htdocs/index.php
            usermod -aG aid_inet mysql 2>/dev/null || true
            usermod -aG aid_inet www-data 2>/dev/null || true
        """.trimIndent()

        val code = runChrootStreaming(script, onProgress)
        val ok = code == 0 && isLamppInstalled()
        onProgress(if (ok) "[OK] LAMPP loopback stack ready (Apache :8080, MariaDB :3306)" else "[ERROR] LAMPP setup failed (exit $code)")
        ok
    }

    suspend fun setupGuiStreaming(onProgress: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        val (mounted, mMsg) = ensureMountedAndConfigured()
        if (!mounted) {
            onProgress("[ERROR] $mMsg")
            return@withContext false
        }
        val code = runChrootStreaming(
            "(apt-get update || true) && DEBIAN_FRONTEND=noninteractive apt-get install -y openbox tigervnc-standalone-server dbus-x11 x11-xserver-utils xterm",
            onProgress
        )
        val ok = code == 0 && isGuiInstalled()
        onProgress(if (ok) "[OK] X11 GUI runtime installed." else "[ERROR] GUI setup failed (exit $code)")
        ok
    }

    suspend fun configureDebianIdentity(
        hostname: String,
        username: String,
        userPassword: String,
        rootPassword: String,
        defaultAsUser: Boolean
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val safeHost = hostname.trim().replace(Regex("[^a-zA-Z0-9-]"), "").ifEmpty { "rootterm" }
        val safeUser = username.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "").ifEmpty { "user" }
        val safeUserPass = userPassword.replace("'", "'\\''")
        val safeRootPass = rootPassword.replace("'", "'\\''")
        val defUserValue = if (defaultAsUser) safeUser else "root"

        val (mounted, msg) = ensureMountedAndConfigured()
        if (!mounted) return@withContext false to msg

        // FR-03: Semantik eksplisit untuk password kosong vs terisi
        val userPassCmd = if (userPassword.isBlank()) {
            "passwd -l \"$safeUser\" >/dev/null 2>&1 || true"
        } else {
            "echo \"$safeUser:$safeUserPass\" | chpasswd"
        }
        val sudoLine = if (userPassword.isBlank()) {
            "$safeUser ALL=(ALL:ALL) NOPASSWD: ALL"
        } else {
            "$safeUser ALL=(ALL:ALL) ALL"
        }
        val rootPassCmd = if (rootPassword.isBlank()) {
            "passwd -l root >/dev/null 2>&1 || true"
        } else {
            "echo \"root:$safeRootPass\" | chpasswd"
        }
        val dbUserClause = if (userPassword.isNotBlank()) {
            """
            CREATE USER IF NOT EXISTS '$safeUser'@'localhost' IDENTIFIED BY '$safeUserPass';
            SET PASSWORD FOR '$safeUser'@'localhost' = PASSWORD('$safeUserPass');
            CREATE USER IF NOT EXISTS '$safeUser'@'127.0.0.1' IDENTIFIED BY '$safeUserPass';
            SET PASSWORD FOR '$safeUser'@'127.0.0.1' = PASSWORD('$safeUserPass');
            GRANT ALL PRIVILEGES ON *.* TO '$safeUser'@'localhost' WITH GRANT OPTION;
            GRANT ALL PRIVILEGES ON *.* TO '$safeUser'@'127.0.0.1' WITH GRANT OPTION;
            """.trimIndent()
        } else ""
        val dbRootClause = if (rootPassword.isNotBlank()) {
            """
            SET PASSWORD FOR 'root'@'localhost' = PASSWORD('$safeRootPass');
            CREATE USER IF NOT EXISTS 'root'@'127.0.0.1' IDENTIFIED BY '$safeRootPass';
            GRANT ALL PRIVILEGES ON *.* TO 'root'@'127.0.0.1' WITH GRANT OPTION;
            """.trimIndent()
        } else ""

        val d = '$'
        val script = """
            printf '%s\n' "$safeHost" > $ROOTFS_DIR/etc/hostname
            printf "127.0.0.1 localhost %s\n::1 localhost\n" "$safeHost" > $ROOTFS_DIR/etc/hosts
            $ENTER /bin/hostname "$safeHost" || exit 1

            $ENTER /usr/bin/env -i HOME=/root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /bin/bash -c '
                if ! command -v sudo >/dev/null 2>&1; then
                    (apt-get update -qq || true) && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq sudo >/dev/null 2>&1 || true
                fi

                groupadd -f wheel
                groupadd -f sudo
                groupadd -g 3003 -f aid_inet

                [ -f /usr/bin/sudo ] && chown 0:0 /usr/bin/sudo && chmod 4755 /usr/bin/sudo
                [ -f /bin/su ] && chown 0:0 /bin/su && chmod 4755 /bin/su
                [ -f /usr/bin/su ] && chown 0:0 /usr/bin/su && chmod 4755 /usr/bin/su
                [ -f /etc/shadow ] && chown 0:shadow /etc/shadow && chmod 640 /etc/shadow

                $rootPassCmd

                DEF_SHELL="/bin/bash"
                [ -x /usr/bin/zsh ] && DEF_SHELL="/usr/bin/zsh"
                [ -x /bin/zsh ] && DEF_SHELL="/bin/zsh"

                if ! id "$safeUser" >/dev/null 2>&1; then
                    useradd -m -s "${d}DEF_SHELL" -G sudo,wheel,aid_inet "$safeUser" 2>/dev/null || useradd -m -s "${d}DEF_SHELL" "$safeUser"
                else
                    usermod -s "${d}DEF_SHELL" -aG sudo,wheel,aid_inet "$safeUser" 2>/dev/null || true
                fi
                $userPassCmd

                mkdir -p /etc/sudoers.d
                printf "%s\n%%wheel ALL=(ALL:ALL) ALL\n%%sudo ALL=(ALL:ALL) ALL\n" "$sudoLine" > /etc/sudoers.d/$safeUser
                chmod 0440 /etc/sudoers.d/$safeUser

                cp -n /root/.bashrc /home/$safeUser/.bashrc 2>/dev/null || true
                if [ -d /root/.oh-my-zsh ] && [ ! -d /home/$safeUser/.oh-my-zsh ]; then
                    cp -a /root/.oh-my-zsh /home/$safeUser/.oh-my-zsh 2>/dev/null || true
                fi
                if [ -f /root/.zshrc ]; then
                    cp /root/.zshrc /home/$safeUser/.zshrc 2>/dev/null || true
                    sed -i "s|/root/.oh-my-zsh|/home/$safeUser/.oh-my-zsh|g" /home/$safeUser/.zshrc 2>/dev/null || true
                fi
                chown -R $safeUser:$safeUser /home/$safeUser 2>/dev/null || true

                if command -v mariadb >/dev/null 2>&1; then
                    /usr/bin/systemctl start mariadb >/dev/null 2>&1 || true
                    mariadb -e "$dbRootClause $dbUserClause FLUSH PRIVILEGES;" >/dev/null 2>&1 || true
                fi
            '
            printf '%s\n' "$defUserValue" > $ROOTFS_DIR/etc/rootterm_default_user
            touch $ROOTFS_DIR/etc/rootterm_configured_v3
        """.trimIndent()

        val ok = runRootQuiet(script)
        ok to if (ok) "Debian identity configured ($defUserValue@$safeHost)" else "Failed to configure Debian identity"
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

        displayLock.withLock {
            startWindow(appName, execCmd, desktopPath, initWidth, initHeight)
        }
    }

    private fun listening(port: Int) = runRootQuiet(listenCheck(port.toString(16).uppercase()))

    private fun startWindow(appName: String, execCmd: String, desktopPath: String,
                            initWidth: Int, initHeight: Int): Pair<ActiveLinuxWindow?, String> {
        if (desktopPath.startsWith("argv:") && execCmd.startsWith("/usr/bin/")) {
            val exe = execCmd.substringBefore(' ').removePrefix("/usr/bin/")
            if (!exe.matches(Regex("[a-zA-Z0-9_.+-]+")) ||
                !runRootQuiet("test -L $ROOTFS_DIR/usr/local/lib/rootterm/home/$exe && $ENTER /usr/bin/test -x /usr/bin/$exe"))
                return null to "GUI command missing. Run refresh."
        }
        LinuxWindowRegistry.findByDesktopPath(desktopPath)?.let { existing ->
            if (listening(existing.port)) {
                if (desktopPath == "argv:firefox" && execCmd.contains(' ')) {
                    val user = runRootOutput("$ENTER /usr/bin/stat -c %U /tmp/.X11-unix/X${existing.displayNum}").trim()
                    if (!user.matches(Regex("[a-zA-Z0-9_-]+"))) return null to "Unknown browser user"
                    val uid = runRootOutput("$ENTER /usr/bin/id -u $user").trim().toIntOrNull()
                        ?: return null to "Unknown browser UID"
                    val cmd = "$ENTER /usr/sbin/runuser -u $user -- /usr/bin/env DISPLAY=:${existing.displayNum} " +
                        "PATH=/usr/bin:/bin DBUS_SESSION_BUS_ADDRESS=unix:path=/run/user/$uid/bus LANG=C.UTF-8 $execCmd"
                    if (!runRootQuiet(cmd, 8000)) return null to "Browser did not accept the link"
                }
                return existing to "Focused"
            }
            LinuxWindowRegistry.unregisterWindow(existing.displayNum)
        }
        val usedDisplays = LinuxWindowRegistry.activeWindows.value.map { it.displayNum }.toSet()
        val displayNum = nextDisplay(usedDisplays) { listening(5900 + it) }
            ?: return null to "All displays are in use"

        val d = '$'
        val rawConfiguredUser = runRootOutput("cat $ROOTFS_DIR/etc/rootterm_default_user 2>/dev/null").trim()
        val allUsers = runRootOutput("$ENTER /usr/bin/awk -F: '${d}3>=1000 && ${d}3<60000{print ${d}1}' /etc/passwd 2>/dev/null").lines().map { it.trim() }.filter { it.isNotEmpty() }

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
            $ENTER /usr/bin/env -i PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /bin/bash <<'RT_GUI'
            install -d -m 755 /run/rootterm || exit 1
            mkdir -p $guiHome/.config/openbox /tmp/.X11-unix
            chmod 1777 /tmp /tmp/.X11-unix /dev/shm 2>/dev/null || true
            rm -f /tmp/.X${displayNum}-lock /tmp/.X11-unix/X${displayNum} \
                  /tmp/xvnc_${displayNum}.log /tmp/openbox_${displayNum}.log /tmp/gui_${displayNum}.log

            if [ -f /etc/xdg/openbox/rc.xml ]; then
                if [ ! -f $guiHome/.config/openbox/rc-app.xml ] || ! grep -q '<application type="dialog"><decor>no</decor>' $guiHome/.config/openbox/rc-app.xml; then
                    cp /etc/xdg/openbox/rc.xml $guiHome/.config/openbox/rc-app.xml
                    sed -i 's|<drawContents>yes</drawContents>|<drawContents>no</drawContents>|g; s|<animateIconify>yes</animateIconify>|<animateIconify>no</animateIconify>|g; s|<number>[0-9]*</number>|<number>1</number>|g; s|</applications>|  <application class="*"><decor>no</decor><maximized>yes</maximized></application>\n  <application type="dialog"><decor>no</decor><maximized>yes</maximized><position force="yes"><x>center</x><y>center</y></position></application>\n</applications>|g' $guiHome/.config/openbox/rc-app.xml
                fi
            fi

            if [ "$guiUser" != "root" ]; then
                /usr/bin/env PATH=/usr/sbin:/usr/bin:/sbin:/bin /bin/sh -c '
                    usermod -aG aid_inet,audio,video "$guiUser" 2>/dev/null || true
                    grep -q "^wireshark:" /etc/group && usermod -aG wireshark "$guiUser" 2>/dev/null || true
                    chown -R "$guiUser:$guiUser" "$guiHome/.config/openbox" 2>/dev/null || true
                ' >/dev/null 2>&1
            fi

            umask 077
            cat << 'APP_WM_EOF'  > /run/rootterm/start_app_${displayNum}.sh
#!/bin/bash
umask 022
export HOME="$guiHome"
export USER="$guiUser"
export LOGNAME="$guiUser"
export DISPLAY=:$displayNum
export MOZ_FAKE_NO_SANDBOX=1
export XDG_RUNTIME_DIR="/tmp"
export PATH="/usr/local/lib/rootterm/browser:/usr/local/bin:/usr/bin:/bin:/usr/local/games:/usr/games"
export BROWSER=/usr/local/lib/rootterm/browser/xdg-open
export LANG=C.UTF-8

cd "$guiHome" || cd /tmp

nohup Xtigervnc :$displayNum -SecurityTypes None -localhost -AlwaysShared -geometry ${w}x${h} -depth 24 -dpi 104 </dev/null >/tmp/xvnc_${displayNum}.log 2>&1 &
vnc_pid=${d}!
for i in 1 2 3 4 5 6 7 8 9 10; do
    ${listenCheck(hexPort)} && break
    sleep 0.2
done

kill -0 "${d}vnc_pid" && ${listenCheck(hexPort)} || exit 1
if [ -f /etc/rootterm_keyboard ]; then
    setxkbmap -layout "${d}(cat /etc/rootterm_keyboard)" || true
fi
nohup dbus-launch --exit-with-session openbox --config-file "$guiHome/.config/openbox/rc-app.xml" </dev/null >/tmp/openbox_${displayNum}.log 2>&1 &
sleep 0.3

nohup $safeCmd </dev/null >/tmp/gui_${displayNum}.log 2>&1 &
app_pid=${d}!
sleep 0.4
kill -0 "${d}app_pid" || { kill "${d}vnc_pid"; exit 1; }
if ${desktopPath == "home:kitty"}; then
    ( while kill -0 "${d}app_pid" 2>/dev/null; do sleep 2; done; kill "${d}vnc_pid" ) &
fi
APP_WM_EOF

            chmod 700 /run/rootterm/start_app_${displayNum}.sh
            chown "$guiUser" /run/rootterm/start_app_${displayNum}.sh
            umask 022


            if [ "$guiUser" = "root" ]; then
                /usr/bin/env -i HOME=/root USER=root PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /bin/bash /run/rootterm/start_app_${displayNum}.sh </dev/null >/dev/null 2>&1
            else
                /usr/bin/env -i HOME="$guiHome" USER="$guiUser" PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin su -l "$guiUser" -s /bin/bash /run/rootterm/start_app_${displayNum}.sh </dev/null >/dev/null 2>&1
            fi
            result=${d}?
            rm -f /run/rootterm/start_app_${displayNum}.sh
            exit "${d}result"
RT_GUI
        """.trimIndent()

        return if (runRootQuiet(startScript) && listening(vncPort)) {
            val win = ActiveLinuxWindow(
                displayNum = displayNum,
                port = vncPort,
                name = appName,
                execCommand = if (desktopPath.startsWith("argv:")) appName else safeCmd,
                desktopPath = desktopPath
            )
            LinuxWindowRegistry.registerWindow(win)
            win to "OK"
        } else {
            val errLog = runRootOutput("$ENTER /usr/bin/cat /tmp/xvnc_${displayNum}.log 2>/dev/null").trim()
            null to (errLog.ifBlank { "Failed to start Xtigervnc on display :$displayNum" })
        }
    }

    suspend fun resizeDisplay(displayNum: Int, width: Int, height: Int): Boolean = withContext(Dispatchers.IO) {
        val w = (width / 2) * 2
        val h = (height / 2) * 2
        val modeName = "m_${w}x${h}"
        val d = '$'
        val resizeScript = """
            $ENTER /usr/bin/env -i DISPLAY=:$displayNum PATH=/usr/local/bin:/usr/bin:/bin /bin/bash -c '
                OUT=${d}(xrandr | grep " connected" | head -1 | cut -d" " -f1)
                [ -z "${d}OUT" ] && OUT="VNC-0"
                xrandr --newmode $modeName 60 $w ${w + 8} ${w + 16} ${w + 24} $h ${h + 1} ${h + 3} ${h + 6} 2>/dev/null || true
                xrandr --addmode "${d}OUT" $modeName 2>/dev/null || true
                xrandr --output "${d}OUT" --mode $modeName
            ' </dev/null >/dev/null 2>&1
        """.trimIndent()
        runRootQuiet(resizeScript)
    }

    suspend fun stopDisplay(displayNum: Int): Boolean = withContext(Dispatchers.IO) {
        displayLock.withLock {
            val check = listenCheck((5900 + displayNum).toString(16).uppercase())
            val stopped = runRootQuiet("""
                test -r /proc/net/tcp || exit 1
                $ENTER /usr/bin/pkill -f '^([^ ]*/)?Xtigervnc :$displayNum ' || true
                for i in 1 2 3 4 5 6 7 8 9 10; do
                    if ! $check; then exit 0; fi
                    sleep 0.2
                done
                exit 1
            """.trimIndent())
            if (stopped) LinuxWindowRegistry.unregisterWindow(displayNum)
            stopped
        }
    }

    suspend fun stopAllDisplays(): Boolean =
        LinuxWindowRegistry.activeWindows.value.map { stopDisplay(it.displayNum) }.all { it }

    suspend fun setPerformanceBoost(enabled: Boolean, displayNum: Int? = null) = withContext(Dispatchers.IO) {
        val d = '$'
        if (enabled) {
            val dispClause = if (displayNum != null) {
                """
                for pid in ${d}(pgrep -f "[X]tigervnc :$displayNum "); do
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
        val lower = execCmd.substringBefore(' ').substringAfterLast('/').lowercase()
        val needsNoSandbox = listOf("code", "vscode", "chromium", "chrome", "electron", "brave", "discord")
        return if (needsNoSandbox.any { lower == it || lower.startsWith("$it-") } && !lower.contains("--no-sandbox")) {
            "$execCmd --no-sandbox --disable-dev-shm-usage --user-data-dir=$guiHome/.gui-profile-$displayNum"
        } else {
            execCmd
        }
    }

    suspend fun installDebianTrixie(bridgeToken: String, profile: InstallProfile, password: String, onProgress: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        profile.problem(password)?.let { error(it) }
        check(isArm64Device()) { "Debian requires ARM64" }
        check(runRootQuiet(installGuard(ROOTFS_DIR))) { "Existing Debian directory or access denied. No files replaced." }
        check(runRootQuiet("test -e /sys/fs/cgroup/cgroup.controllers && test -x /system/bin/unshare")) {
            "Missing cgroup v2 or unshare. Android shell is still available."
        }
        check(android.os.StatFs(context.filesDir.absolutePath).availableBytes >= 1536L * 1024 * 1024) { "Free at least 1.5 GiB of internal storage" }
        val archive = File(context.cacheDir, ARCHIVE)
        try {
            onProgress("Checking bundled Debian ARM64 archive...")
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            context.assets.open(ARCHIVE).use { source ->
                java.security.DigestInputStream(source, digest).use { verified ->
                    archive.outputStream().use { verified.copyTo(it, 128 * 1024) }
                }
            }
            check(digest.digest().joinToString("") { "%02x".format(it) } == SHA256) {
                "Debian archive checksum mismatch"
            }
            val installer = context.assets.open("install-offline.sh").bufferedReader().use { it.readText() }
                .replace("# PERSONALIZE_SCRIPT", context.assets.open("personalize.sh").bufferedReader().use { it.readText() })
            val script = "set -- '${archive.absolutePath}' '$ROOTFS_DIR' ${profile.arguments()}\n$installer"
            val su = ShellManager.findSuPath() ?: "su"
            onProgress("Installing Debian, systemd and Kitty offline. Keep the launcher open.")
            val (ok, output) = runBounded(ProcessBuilder(su, "-mm", "-c", script), 900_000, inputLine = password)
            output.lines().filter(String::isNotBlank).forEach(onProgress)
            check(ok && isInstalled()) { "Offline installation failed. Check the log and retry in Vault." }
        } finally {
            archive.delete()
        }
        val (ready, reason) = ensureMountedAndConfigured(bridgeToken)
        onProgress(reason)
        ready
    }

    private fun runChrootStreaming(cmd: String, onLine: (String) -> Unit, bootstrap: Boolean = false): Int {
        return try {
            val su = ShellManager.findSuPath() ?: "su"
            val safe = cmd.replace("'", "'\\''")
            val entry = if (bootstrap) "chroot $ROOTFS_DIR" else ENTER
            val full = "$entry /usr/bin/env -i HOME=/root DEBIAN_FRONTEND=noninteractive PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin /bin/sh -c '$safe'"
            val p = ProcessBuilder(su, "-mm", "-c", full).redirectErrorStream(true).start()
            BufferedReader(InputStreamReader(p.inputStream)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    onLine(line ?: "")
                }
            }
            p.waitFor()
        } catch (e: Exception) {
            onLine("[ERROR] ${e.message}")
            -1
        }
    }

    private fun runRootQuiet(script: String, timeoutMs: Long = 30000): Boolean {
        return try {
            val su = ShellManager.findSuPath() ?: "su"
            runBounded(ProcessBuilder(su, "-mm", "-c", script), timeoutMs, 0).first
        } catch (_: Exception) {
            false
        }
    }

    private fun runRootOutput(script: String): String {
        return try {
            val su = ShellManager.findSuPath() ?: "su"
            runBounded(ProcessBuilder(su, "-mm", "-c", script)).let { if (it.first) it.second else "" }
        } catch (_: Exception) {
            ""
        }
    }
}
