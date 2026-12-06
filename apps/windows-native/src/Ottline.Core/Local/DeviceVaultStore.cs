using System.Globalization;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;
using FILETIME = System.Runtime.InteropServices.ComTypes.FILETIME;

namespace Ottline.Core.Local;

public sealed record DeviceVaultRecord(
    [property: JsonPropertyName("schemaVersion")] int SchemaVersion,
    [property: JsonPropertyName("userId")] string UserId,
    [property: JsonPropertyName("deviceId")] string DeviceId,
    [property: JsonPropertyName("pairingCode")] string? PairingCode,
    [property: JsonPropertyName("windowsUserScope")] string? WindowsUserScope,
    [property: JsonPropertyName("updatedAt")] string UpdatedAt
);

public enum DeviceVaultReadOutcome
{
    Found,
    NotFound,
    ReadFailed
}

public sealed record DeviceVaultReadResult(
    DeviceVaultReadOutcome Outcome,
    DeviceVaultRecord? Record = null
);

public interface IDeviceVaultStore
{
    DeviceVaultReadResult ProbeLocalDeviceCredential();
    DeviceVaultRecord? ReadLocalDeviceCredential() => ProbeLocalDeviceCredential().Record;
    bool WriteLocalDeviceCredential(string userId, string deviceId, string? pairingCode);
    bool DeleteLocalDeviceCredential();
}

/// <summary>
/// No-op vault store used when tests instantiate OttlineRepository with a temporary SQLite DB
/// without supplying an explicit IDeviceVaultStore, ensuring tests never touch real user credentials.
/// </summary>
public sealed class NullDeviceVaultStore : IDeviceVaultStore
{
    public static NullDeviceVaultStore Instance { get; } = new();

    private NullDeviceVaultStore()
    {
    }

    public DeviceVaultReadResult ProbeLocalDeviceCredential() => new(DeviceVaultReadOutcome.NotFound);
    public DeviceVaultRecord? ReadLocalDeviceCredential() => null;
    public bool WriteLocalDeviceCredential(string userId, string deviceId, string? pairingCode) => false;
    public bool DeleteLocalDeviceCredential() => true;
}

/// <summary>
/// Thread-safe in-memory IDeviceVaultStore for deterministic unit tests, including multi-user scope
/// isolation and fault injection.
/// </summary>
public sealed class InMemoryDeviceVaultStore : IDeviceVaultStore
{
    private readonly object _gate = new();
    private DeviceVaultRecord? _record;

    public string CurrentUserScope { get; set; } = "S-1-5-21-TEST-USER-1";
    public bool ThrowOnRead { get; set; }
    public int FailNextReadsCount { get; set; }
    public bool ThrowOnWrite { get; set; }
    public bool ThrowOnDelete { get; set; }
    public int WriteCount { get; private set; }
    public int DeleteCount { get; private set; }

    public DeviceVaultRecord? RawRecord
    {
        get
        {
            lock (_gate)
            {
                return _record;
            }
        }
        set
        {
            lock (_gate)
            {
                _record = value;
            }
        }
    }

    public DeviceVaultReadResult ProbeLocalDeviceCredential()
    {
        lock (_gate)
        {
            if (FailNextReadsCount > 0)
            {
                FailNextReadsCount--;
                return new DeviceVaultReadResult(DeviceVaultReadOutcome.ReadFailed);
            }
            if (ThrowOnRead)
            {
                return new DeviceVaultReadResult(DeviceVaultReadOutcome.ReadFailed);
            }
            if (_record == null)
            {
                return new DeviceVaultReadResult(DeviceVaultReadOutcome.NotFound);
            }
            if (!Guid.TryParse(_record.UserId, out _) || !Guid.TryParse(_record.DeviceId, out _))
            {
                return new DeviceVaultReadResult(DeviceVaultReadOutcome.ReadFailed);
            }
            if (!string.IsNullOrWhiteSpace(_record.WindowsUserScope)
                && !string.IsNullOrWhiteSpace(CurrentUserScope)
                && !string.Equals(_record.WindowsUserScope, CurrentUserScope, StringComparison.OrdinalIgnoreCase))
            {
                return new DeviceVaultReadResult(DeviceVaultReadOutcome.NotFound);
            }
            return new DeviceVaultReadResult(DeviceVaultReadOutcome.Found, _record);
        }
    }

    public DeviceVaultRecord? ReadLocalDeviceCredential() => ProbeLocalDeviceCredential().Record;

    public bool WriteLocalDeviceCredential(string userId, string deviceId, string? pairingCode)
    {
        if (!Guid.TryParse(userId, out _) || !Guid.TryParse(deviceId, out _))
        {
            return false;
        }

        lock (_gate)
        {
            if (ThrowOnWrite) return false;
            var normalizedCode = string.IsNullOrWhiteSpace(pairingCode) ? null : pairingCode.Trim();
            _record = new DeviceVaultRecord(
                SchemaVersion: 1,
                UserId: userId.Trim(),
                DeviceId: deviceId.Trim(),
                PairingCode: normalizedCode,
                WindowsUserScope: CurrentUserScope,
                UpdatedAt: DateTimeOffset.UtcNow.ToString("O", CultureInfo.InvariantCulture)
            );
            WriteCount++;
            return true;
        }
    }

    public bool DeleteLocalDeviceCredential()
    {
        lock (_gate)
        {
            if (ThrowOnDelete) return false;
            _record = null;
            DeleteCount++;
            return true;
        }
    }
}

/// <summary>
/// Persists the local device identity (userId, deviceId, pairingCode) in Windows Credential Manager
/// under CRED_TYPE_GENERIC + CRED_PERSIST_LOCAL_MACHINE so that Store MSIX uninstall/reinstall on
/// the same PC and same Windows user restores the user's timeline without leaking to other users
/// or roaming to other PCs.
/// </summary>
public sealed class WindowsCredentialVaultStore : IDeviceVaultStore
{
    public const string DefaultTargetName = "ottline:vault.device_local";

    private const uint CredTypeGeneric = 1;
    private const uint CredPersistLocalMachine = 2;
    private const int ErrorNotFound = 1168;
    private const uint TokenQuery = 0x0008;
    private const int TokenInformationClassUser = 1;
    private const string CredentialUserName = "ottline-device-local";

    private readonly string _targetName;
    private readonly Func<string?> _userScopeProvider;

    public WindowsCredentialVaultStore(
        string targetName = DefaultTargetName,
        Func<string?>? userScopeProvider = null)
    {
        _targetName = string.IsNullOrWhiteSpace(targetName) ? DefaultTargetName : targetName.Trim();
        _userScopeProvider = userScopeProvider ?? ResolveCurrentWindowsUserScope;
    }

    public string TargetName => _targetName;

    public DeviceVaultReadResult ProbeLocalDeviceCredential()
    {
        if (!OperatingSystem.IsWindows())
        {
            return new DeviceVaultReadResult(DeviceVaultReadOutcome.NotFound);
        }

        var credPtr = IntPtr.Zero;
        try
        {
            if (!CredReadW(_targetName, CredTypeGeneric, 0, out credPtr))
            {
                var err = Marshal.GetLastWin32Error();
                return err == ErrorNotFound
                    ? new DeviceVaultReadResult(DeviceVaultReadOutcome.NotFound)
                    : new DeviceVaultReadResult(DeviceVaultReadOutcome.ReadFailed);
            }

            if (credPtr == IntPtr.Zero)
            {
                return new DeviceVaultReadResult(DeviceVaultReadOutcome.ReadFailed);
            }

            var native = Marshal.PtrToStructure<CREDENTIALW>(credPtr);
            if (native.CredentialBlob == IntPtr.Zero || native.CredentialBlobSize == 0)
            {
                return new DeviceVaultReadResult(DeviceVaultReadOutcome.ReadFailed);
            }

            var bytes = new byte[native.CredentialBlobSize];
            Marshal.Copy(native.CredentialBlob, bytes, 0, bytes.Length);
            var json = Encoding.UTF8.GetString(bytes);

            var parsed = JsonSerializer.Deserialize<DeviceVaultRecord>(json);
            if (parsed == null
                || !Guid.TryParse(parsed.UserId, out _)
                || !Guid.TryParse(parsed.DeviceId, out _))
            {
                return new DeviceVaultReadResult(DeviceVaultReadOutcome.ReadFailed);
            }

            var currentScope = _userScopeProvider();
            if (!string.IsNullOrWhiteSpace(parsed.WindowsUserScope)
                && !string.IsNullOrWhiteSpace(currentScope)
                && !string.Equals(parsed.WindowsUserScope.Trim(), currentScope.Trim(), StringComparison.OrdinalIgnoreCase))
            {
                return new DeviceVaultReadResult(DeviceVaultReadOutcome.NotFound);
            }

            var normalized = parsed with
            {
                UserId = parsed.UserId.Trim(),
                DeviceId = parsed.DeviceId.Trim(),
                PairingCode = string.IsNullOrWhiteSpace(parsed.PairingCode) ? null : parsed.PairingCode.Trim()
            };
            return new DeviceVaultReadResult(DeviceVaultReadOutcome.Found, normalized);
        }
        catch
        {
            // Fault-isolated: distinguish transient read failure from NotFound without logging raw credentials.
            return new DeviceVaultReadResult(DeviceVaultReadOutcome.ReadFailed);
        }
        finally
        {
            if (credPtr != IntPtr.Zero)
            {
                CredFree(credPtr);
            }
        }
    }

    public DeviceVaultRecord? ReadLocalDeviceCredential() => ProbeLocalDeviceCredential().Record;

    public bool WriteLocalDeviceCredential(string userId, string deviceId, string? pairingCode)
    {
        if (!OperatingSystem.IsWindows())
        {
            return false;
        }

        if (!Guid.TryParse(userId, out _) || !Guid.TryParse(deviceId, out _))
        {
            return false;
        }

        var targetPtr = IntPtr.Zero;
        var userNamePtr = IntPtr.Zero;
        var blobPtr = IntPtr.Zero;
        try
        {
            var payload = new DeviceVaultRecord(
                SchemaVersion: 1,
                UserId: userId.Trim(),
                DeviceId: deviceId.Trim(),
                PairingCode: string.IsNullOrWhiteSpace(pairingCode) ? null : pairingCode.Trim(),
                WindowsUserScope: _userScopeProvider(),
                UpdatedAt: DateTimeOffset.UtcNow.ToString("O", CultureInfo.InvariantCulture)
            );

            var bytes = Encoding.UTF8.GetBytes(JsonSerializer.Serialize(payload));
            blobPtr = Marshal.AllocHGlobal(bytes.Length);
            Marshal.Copy(bytes, 0, blobPtr, bytes.Length);

            targetPtr = Marshal.StringToCoTaskMemUni(_targetName);
            userNamePtr = Marshal.StringToCoTaskMemUni(CredentialUserName);

            var credential = new CREDENTIALW
            {
                Flags = 0,
                Type = CredTypeGeneric,
                TargetName = targetPtr,
                Comment = IntPtr.Zero,
                LastWritten = default,
                CredentialBlobSize = (uint)bytes.Length,
                CredentialBlob = blobPtr,
                Persist = CredPersistLocalMachine,
                AttributeCount = 0,
                Attributes = IntPtr.Zero,
                TargetAlias = IntPtr.Zero,
                UserName = userNamePtr
            };

            return CredWriteW(ref credential, 0);
        }
        catch
        {
            // Fault-isolated: never crash app or log raw credentials.
            return false;
        }
        finally
        {
            if (blobPtr != IntPtr.Zero) Marshal.FreeHGlobal(blobPtr);
            if (targetPtr != IntPtr.Zero) Marshal.FreeCoTaskMem(targetPtr);
            if (userNamePtr != IntPtr.Zero) Marshal.FreeCoTaskMem(userNamePtr);
        }
    }

    public bool DeleteLocalDeviceCredential()
    {
        if (!OperatingSystem.IsWindows())
        {
            return true;
        }

        try
        {
            if (CredDeleteW(_targetName, CredTypeGeneric, 0))
            {
                return true;
            }

            var err = Marshal.GetLastWin32Error();
            return err == ErrorNotFound;
        }
        catch
        {
            return false;
        }
    }

    public static string? ResolveCurrentWindowsUserScope()
    {
        if (!OperatingSystem.IsWindows())
        {
            return null;
        }

        var sid = TryGetCurrentWindowsUserSid();
        if (!string.IsNullOrWhiteSpace(sid))
        {
            return sid;
        }

        var user = Environment.UserName;
        if (string.IsNullOrWhiteSpace(user))
        {
            return null;
        }

        var domain = Environment.UserDomainName;
        return string.IsNullOrWhiteSpace(domain) ? user : $"{domain}\\{user}";
    }

    private static string? TryGetCurrentWindowsUserSid()
    {
        var tokenHandle = IntPtr.Zero;
        var tokenInfoPtr = IntPtr.Zero;
        var sidStringPtr = IntPtr.Zero;
        try
        {
            if (!OpenProcessToken(GetCurrentProcess(), TokenQuery, out tokenHandle) || tokenHandle == IntPtr.Zero)
            {
                return null;
            }

            GetTokenInformation(tokenHandle, TokenInformationClassUser, IntPtr.Zero, 0, out var neededLength);
            if (neededLength == 0)
            {
                return null;
            }

            tokenInfoPtr = Marshal.AllocHGlobal((int)neededLength);
            if (!GetTokenInformation(tokenHandle, TokenInformationClassUser, tokenInfoPtr, neededLength, out _))
            {
                return null;
            }

            var tokenUser = Marshal.PtrToStructure<TOKEN_USER>(tokenInfoPtr);
            if (tokenUser.User.Sid == IntPtr.Zero)
            {
                return null;
            }

            if (!ConvertSidToStringSidW(tokenUser.User.Sid, out sidStringPtr) || sidStringPtr == IntPtr.Zero)
            {
                return null;
            }

            return Marshal.PtrToStringUni(sidStringPtr);
        }
        catch
        {
            return null;
        }
        finally
        {
            if (sidStringPtr != IntPtr.Zero) LocalFree(sidStringPtr);
            if (tokenInfoPtr != IntPtr.Zero) Marshal.FreeHGlobal(tokenInfoPtr);
            if (tokenHandle != IntPtr.Zero) CloseHandle(tokenHandle);
        }
    }

    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
    private struct CREDENTIALW
    {
        public uint Flags;
        public uint Type;
        public IntPtr TargetName;
        public IntPtr Comment;
        public FILETIME LastWritten;
        public uint CredentialBlobSize;
        public IntPtr CredentialBlob;
        public uint Persist;
        public uint AttributeCount;
        public IntPtr Attributes;
        public IntPtr TargetAlias;
        public IntPtr UserName;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct SID_AND_ATTRIBUTES
    {
        public IntPtr Sid;
        public uint Attributes;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct TOKEN_USER
    {
        public SID_AND_ATTRIBUTES User;
    }

    [DllImport("Advapi32.dll", EntryPoint = "CredWriteW", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern bool CredWriteW([In] ref CREDENTIALW userCredential, [In] uint flags);

    [DllImport("Advapi32.dll", EntryPoint = "CredReadW", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern bool CredReadW(
        [In] string target,
        [In] uint type,
        [In] uint reservedFlag,
        out IntPtr credentialPtr);

    [DllImport("Advapi32.dll", EntryPoint = "CredDeleteW", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern bool CredDeleteW(
        [In] string target,
        [In] uint type,
        [In] uint flags);

    [DllImport("Advapi32.dll", EntryPoint = "CredFree", SetLastError = true)]
    private static extern void CredFree([In] IntPtr cred);

    [DllImport("Advapi32.dll", SetLastError = true)]
    private static extern bool OpenProcessToken(
        IntPtr processHandle,
        uint desiredAccess,
        out IntPtr tokenHandle);

    [DllImport("Advapi32.dll", SetLastError = true)]
    private static extern bool GetTokenInformation(
        IntPtr tokenHandle,
        int tokenInformationClass,
        IntPtr tokenInformation,
        uint tokenInformationLength,
        out uint returnLength);

    [DllImport("Advapi32.dll", EntryPoint = "ConvertSidToStringSidW", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern bool ConvertSidToStringSidW(IntPtr pSid, out IntPtr ptrSid);

    [DllImport("Kernel32.dll")]
    private static extern IntPtr GetCurrentProcess();

    [DllImport("Kernel32.dll", SetLastError = true)]
    private static extern bool CloseHandle(IntPtr hObject);

    [DllImport("Kernel32.dll", SetLastError = true)]
    private static extern IntPtr LocalFree(IntPtr hMem);
}
