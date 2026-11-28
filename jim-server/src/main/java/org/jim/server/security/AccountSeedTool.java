package org.jim.server.security;

/**
 * 账号初始化命令行工具（一期）。
 *
 * 用法：
 *   AccountSeedTool hash &lt;password&gt; [iterations]
 *   AccountSeedTool create &lt;jdbcUrl&gt; &lt;dbUser&gt; &lt;dbPassword&gt; &lt;userId&gt; &lt;username&gt; &lt;password&gt;
 *
 * hash 模式用于生成可手工写入 im_account.password_hash 的值；
 * create 模式直接通过 JdbcAccountStore 创建账号。
 */
public final class AccountSeedTool {

    private AccountSeedTool() {
    }

    public static void main(String[] args) throws Exception {
        if (args == null || args.length == 0 || "hash".equalsIgnoreCase(args[0])) {
            if (args == null || args.length < 2) {
                usage();
                return;
            }
            int iterations = args.length > 2 ? parseIterations(args[2]) : PasswordHasher.DEFAULT_ITERATIONS;
            System.out.println(PasswordHasher.hash(args[1], iterations));
            return;
        }
        if ("create".equalsIgnoreCase(args[0])) {
            if (args.length < 7) {
                usage();
                return;
            }
            Account account = new Account(args[4], args[5], PasswordHasher.hash(args[6]));
            account.setNick(args[5]);
            AccountStore store = new JdbcAccountStore(args[1], args[2], args[3]);
            boolean created = store.create(account);
            System.out.println(created ? "account created: " + args[4] : "account create failed");
            return;
        }
        usage();
    }

    private static int parseIterations(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return PasswordHasher.DEFAULT_ITERATIONS;
        }
    }

    private static void usage() {
        System.out.println("Usage:");
        System.out.println("  AccountSeedTool hash <password> [iterations]");
        System.out.println("  AccountSeedTool create <jdbcUrl> <dbUser> <dbPassword> <userId> <username> <password>");
    }
}
