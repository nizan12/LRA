<?php
// ==========================
// BASIC ENV DETECTION
// ==========================
$isLocal = in_array($_SERVER['REMOTE_ADDR'] ?? '', ['127.0.0.1', '::1'], true);

if (isset($_GET['q'])) {
    $query = $_GET['q'];

    if ($query === 'info') {
        if ($isLocal) {
            phpinfo();
            exit;
        }
        http_response_code(403);
        exit('Forbidden');
    }

    http_response_code(404);
    exit('Invalid query parameter.');
}
?>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Laragon</title>
    <style>
        html, body {
            height: 100%;
            margin: 0;
            padding: 0;
            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
            background-color: #f9f9f9;
            color: #333;
        }
        .container {
            display: flex;
            justify-content: center;
            align-items: center;
            height: 100%;
            text-align: center;
            padding: 20px;
        }
        .content {
            max-width: 720px;
            padding: 64px 40px;
            background: #fff;
            border-radius: 12px;
            box-shadow: 0 4px 12px rgba(0, 0, 0, 0.08);
        }
        .title { font-size: 56px; margin: 0; }
        .info { margin-top: 20px; font-size: 18px; line-height: 1.6; }
        .info a, .opt a { color: #0891b2; text-decoration: none; }
        .opt { margin-top: 28px; }
    </style>
</head>
<body>
<div class="container">
    <div class="content">
        <h1 class="title">Laragon</h1>
        <div class="info">
            <?php if ($isLocal): ?>
                <p><?= htmlspecialchars($_SERVER['SERVER_SOFTWARE'] ?? 'PHP Built-in Server', ENT_QUOTES, 'UTF-8'); ?></p>
                <p>
                    PHP version: <?= htmlspecialchars(PHP_VERSION, ENT_QUOTES, 'UTF-8'); ?>
                    <a title="phpinfo()" href="/?q=info">info</a>
                </p>
                <p>
                    Document Root:
                    <?= htmlspecialchars($_SERVER['DOCUMENT_ROOT'] ?? '', ENT_QUOTES, 'UTF-8'); ?>
                </p>
            <?php else: ?>
                <p>Server is running</p>
                <p>PHP is enabled</p>
            <?php endif; ?>
        </div>
        <div class="opt">
            <p><a href="https://laragon.org/docs" target="_blank" rel="noopener">Getting Started</a></p>
        </div>
    </div>
</div>
</body>
</html>
