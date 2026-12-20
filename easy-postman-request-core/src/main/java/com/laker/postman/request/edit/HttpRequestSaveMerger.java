package com.laker.postman.request.edit;

import com.laker.postman.request.model.HttpRequestItem;
import lombok.experimental.UtilityClass;

@UtilityClass
public class HttpRequestSaveMerger {

    public HttpRequestItem mergeExisting(HttpRequestItem persisted, HttpRequestItem edited) {
        if (edited == null) {
            return null;
        }
        if (persisted == null) {
            return edited;
        }

        edited.setName(persisted.getName());
        // An empty saved list also replaces stale Examples held by the editor.
        if (persisted.getResponse() != null) {
            edited.setResponse(persisted.getResponse());
        }
        return edited;
    }
}
