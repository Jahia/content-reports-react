import React, {useContext, useEffect, useRef, useState} from 'react';
import PropTypes from 'prop-types';
import {useTranslation} from 'react-i18next';
import {ACCESS_REVIEW_USER_QUERY, ACCESS_REVIEW_USERS_QUERY} from '../../../graphql/accessReviewQueries';
import ErrorMessage from './ErrorMessage';
import ReviewResult from './ReviewResult';
import {SiteContext} from './SiteContext';
import TextField from './TextField';
import {useReviewView} from './useReviewView';
import {entryColumns, fileNamePart, formatRole} from './formats';
import styles from './AccessReview.module.scss';

// The server gives no more users than this
const MAX_USERS = 20;
const NO_SEARCH = {users: null, error: null, isLoading: false};

const foundText = (users, siteKey, t) => {
    if (users.length === 0) {
        return t(siteKey ? 'accessReview.user.siteNotFound' : 'accessReview.user.notFound');
    }

    return users.length < MAX_USERS ? t('accessReview.user.found', {number: users.length}) : t('accessReview.user.many', {number: MAX_USERS});
};

/** The data of the server can be one minute old: a new user is searched again in fresh data. */
const findUsers = async (executeQuery, search) => {
    const find = async refresh => (await executeQuery(ACCESS_REVIEW_USERS_QUERY, {search, refresh}))?.admin?.contentReportsAccessReview?.users || [];
    const users = await find(false);
    return users.length > 0 ? users : find(true);
};

const UserView = ({executeQuery}) => {
    const {t} = useTranslation('contentReportReact');
    const siteKey = useContext(SiteContext);
    const [text, setText] = useState('');
    const [hasError, setHasError] = useState(false);
    const [attempt, setAttempt] = useState(0);
    const [search, setSearch] = useState(NO_SEARCH);
    const [userPath, setUserPath] = useState(null);
    const lastSearch = useRef(0);
    const view = useReviewView({
        executeQuery,
        query: ACCESS_REVIEW_USER_QUERY,
        fileName: `user-${fileNamePart(userPath?.split('/').pop())}`,
        filters: userPath && {userPath}
    });

    useEffect(() => () => {
        lastSearch.current += 1;
    }, []);

    const handleSearch = async event => {
        event.preventDefault();
        const name = text.trim();
        setHasError(!name);
        setAttempt(attempt + 1);
        if (!name) {
            return;
        }

        lastSearch.current += 1;
        const request = lastSearch.current;
        // An answer that arrives after a newer search is dropped
        const update = change => request === lastSearch.current && setSearch({...NO_SEARCH, ...change});
        setUserPath(null);
        update({isLoading: true});
        try {
            update({users: await findUsers(executeQuery, name)});
        } catch (error) {
            update({error});
        }
    };

    return (
        <>
            <form noValidate className={styles.toolbar} role="search" onSubmit={handleSearch}>
                <TextField
                    id="content-reports-access-review-search"
                    label={t('accessReview.user.search')}
                    hint={t('accessReview.user.hint')}
                    error={hasError ? t('accessReview.user.required') : undefined}
                    attempt={attempt}
                    value={text}
                    onChange={setText}
                />
                <button type="submit" className={styles.primaryButton}>{t('accessReview.user.find')}</button>
            </form>
            <p className={styles.status} role="status">
                {search.isLoading && t('accessReview.loading')}
                {search.users && foundText(search.users, siteKey, t)}
            </p>
            {search.error && <ErrorMessage error={search.error}/>}
            {search.users?.length > 0 && (
                // Safari needs the role: it takes a list without bullets for plain text
                <ul className={styles.choices} role="list" aria-label={t('accessReview.user.choices')}>
                    {search.users.map(path => (
                        <li key={path}>
                            <button type="button" className={styles.choice} aria-current={path === userPath ? 'true' : undefined} onClick={() => setUserPath(path)}>{path}</button>
                        </li>
                    ))}
                </ul>
            )}
            {userPath && (
                <ReviewResult
                    view={view}
                    caption={t('accessReview.user.caption', {user: userPath})}
                    emptyText={t(siteKey ? 'accessReview.user.siteEmpty' : 'accessReview.user.empty')}
                    columns={[
                        {key: 'role', label: t('accessReview.columns.role'), render: row => formatRole(row.role, t)},
                        ...entryColumns(t)
                    ]}
                />
            )}
        </>
    );
};

UserView.propTypes = {
    executeQuery: PropTypes.func.isRequired
};

export default UserView;
