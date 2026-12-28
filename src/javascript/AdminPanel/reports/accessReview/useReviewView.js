import {useCallback, useEffect, useRef, useState} from 'react';
import {saveAsFile} from '../reportClient';

export const PAGE_SIZE = 50;

const NOTHING = {page: null, offset: 0, error: null, isLoading: false, isLoaded: false};

const viewOf = data => data?.admin?.contentReportsAccessReview?.view;

/**
 * Loads the pages of one view, and exports all its lines.
 *
 * @param {Function} executeQuery
 * @param {string} query one of the view queries
 * @param {string} fileName the start of the name of the CSV file
 * @param {object|null} filters the variables of the query, or null when nothing is chosen
 */
export const useReviewView = ({executeQuery, query, fileName, filters}) => {
    const [state, setState] = useState(NOTHING);
    const lastRequest = useRef(0);
    // The filters are a new object at each render: their text tells when they change
    const filterText = filters ? JSON.stringify(filters) : null;

    const load = useCallback(async (offset, refresh = false) => {
        lastRequest.current += 1;
        const request = lastRequest.current;
        // An answer that arrives after a newer request is dropped
        const update = change => request === lastRequest.current && setState(change);
        update(previous => ({...previous, error: null, isLoading: true}));
        try {
            const data = await executeQuery(query, {...JSON.parse(filterText), offset, limit: PAGE_SIZE, refresh, withCsv: false});
            update({page: viewOf(data), offset, error: null, isLoading: false, isLoaded: true});
        } catch (error) {
            update({...NOTHING, error});
        }
    }, [executeQuery, query, filterText]);

    useEffect(() => {
        setState(NOTHING);
        if (filterText) {
            load(0);
        }

        return () => {
            lastRequest.current += 1;
        };
    }, [filterText, load]);

    const exportCsv = async () => {
        setState(previous => ({...previous, error: null}));
        try {
            const view = viewOf(await executeQuery(query, {...JSON.parse(filterText), offset: 0, limit: 1, refresh: false, withCsv: true}));
            // A file has no warning, so its name says that something is missing
            const suffix = view.gaps.complete ? '' : '-incomplete';
            saveAsFile(view.csv, `access-review-${fileName}-${view.readAt.slice(0, 10)}${suffix}.csv`);
        } catch (error) {
            setState(previous => ({...previous, error}));
        }
    };

    return {
        ...state,
        goTo: load,
        refresh: () => load(0, true),
        exportCsv
    };
};
