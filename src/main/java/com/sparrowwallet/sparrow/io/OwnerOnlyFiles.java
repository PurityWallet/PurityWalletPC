package com.sparrowwallet.sparrow.io;

import com.sparrowwallet.drongo.OsType;
import com.sun.security.auth.module.NTSystem;

import java.io.IOException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipal;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public final class OwnerOnlyFiles {
    private OwnerOnlyFiles() {}

    public static void createDirectory(Path path) throws IOException {
        try {
            Files.createDirectory(path, ownerOnly(path, true));
        } catch(FileAlreadyExistsException e) {
            restrict(path, true, false);
            return;
        }
        restrict(path, true, true);
    }

    public static void createFile(Path path) throws IOException {
        openNewFile(path).close();
    }

    private static FileAttribute<?> ownerOnly(Path path, boolean directory) throws IOException {
        if(OsType.getCurrent() != OsType.WINDOWS) {
            return PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------"));
        }
        List<AclEntry> acl = ownerAcl(path);
        return new FileAttribute<List<AclEntry>>() {
            public String name() {
                return "acl:acl";
            }

            public List<AclEntry> value() {
                return acl;
            }
        };
    }

    private static List<AclEntry> ownerAcl(Path path) throws IOException {
        NTSystem account = new NTSystem();
        if(account.getDomain() == null || account.getName() == null || account.getUserSID() == null) {
            throw new IOException("Could not identify the current Windows account");
        }
        UserPrincipal user = path.getFileSystem().getUserPrincipalLookupService()
                .lookupPrincipalByName(account.getDomain() + "\\" + account.getName());
        return List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(user)
                .setPermissions(EnumSet.allOf(AclEntryPermission.class)).build());
    }

    public static void restrictFile(Path path) throws IOException {
        restrict(path, false, false);
    }

    private static void restrict(Path path, boolean directory, boolean created) throws IOException {
        boolean expectedType = directory ? Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)
                : Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
        if(!expectedType) {
            throw new IOException("Invalid private file path: " + path);
        }
        if(OsType.getCurrent() == OsType.WINDOWS) {
            AclFileAttributeView view = Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
            if(view == null) {
                throw new IOException("Windows ACLs are unavailable: " + path);
            }
            List<AclEntry> expected = ownerAcl(path);
            UserPrincipal user = expected.getFirst().principal();
            if(!created && !view.getOwner().equals(user)) {
                throw new IOException("Private files must be owned by the current user: " + path);
            }
            if(!view.getAcl().equals(expected)) {
                view.setAcl(expected);
            }
            // Windows can assign a group from the token as the default owner, even with an owner-only ACL.
            if(created && !view.getOwner().equals(user)) {
                view.setOwner(user);
            }
            if(!view.getOwner().equals(user) || !view.getAcl().equals(expected)) {
                throw new IOException("Could not restrict the Windows permissions on " + path);
            }
        } else {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(directory ? "rwx------" : "rw-------"));
        }
    }

    static SeekableByteChannel openNewFile(Path path) throws IOException {
        var channel = Files.newByteChannel(path, Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), ownerOnly(path, false));
        try {
            restrict(path, false, true);
            return channel;
        } catch(IOException | RuntimeException e) {
            channel.close();
            Files.deleteIfExists(path);
            throw e;
        }
    }
}
