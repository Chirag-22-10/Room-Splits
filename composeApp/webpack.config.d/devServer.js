// Serve index.html for app routes like /join/CODE so shared links open the app in development.
if (config.devServer) {
    config.devServer.historyApiFallback = true;
}
